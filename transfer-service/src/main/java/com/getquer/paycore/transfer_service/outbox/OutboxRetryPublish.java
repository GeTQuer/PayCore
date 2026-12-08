package com.getquer.paycore.transfer_service.outbox;

import com.getquer.paycore.transfer_service.entity.OutboxEvent;
import com.getquer.paycore.transfer_service.repository.OutboxEventRepository;
import com.getquer.paycore.transfer_service.status.OutboxEventStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Slf4j
@Service
@RequiredArgsConstructor
public class OutboxRetryPublish {

    private final OutboxEventRepository outboxRepository;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final OutboxService outboxService;
    private final TransactionTemplate transactionTemplate;

    public void publishRetries() {
        List<OutboxEvent> claimed = transactionTemplate.execute(e->{
            var events = outboxRepository.findRetryTransfersToSend();
            events.forEach(event-> {
                event.setNextRetryAt(Instant.now().plusSeconds(60));
                event.setStatus(OutboxEventStatus.PROCESSING);
                event.setAttemptCount(event.getAttemptCount() + 1);
            });
            return events;
        });
        if (claimed == null || claimed.isEmpty()) {
            return;
        }
        log.info("Начинаем повторную публикацию событий: count={}", claimed.size());

        for (OutboxEvent event : claimed) {
            try {
                kafkaTemplate.send(
                        event.getTopic(),
                        event.getOperationId().toString(),
                        event.getPayload()
                ).get(2, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                outboxService.markPending(event.getEventId(), e.toString());
                return;
            }catch (ExecutionException| TimeoutException | RuntimeException e){
                outboxService.markPending(event.getEventId(), e.toString());
                continue;
            }
            outboxService.markPublished(event);
        }
    }
}
