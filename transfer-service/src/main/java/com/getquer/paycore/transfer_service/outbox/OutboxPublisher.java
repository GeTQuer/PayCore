package com.getquer.paycore.transfer_service.outbox;

import com.getquer.paycore.transfer_service.status.OutboxEventStatus;
import com.getquer.paycore.transfer_service.entity.OutboxEvent;
import com.getquer.paycore.transfer_service.repository.OutboxEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.transaction.support.TransactionTemplate;

@Slf4j
@Service
@RequiredArgsConstructor
public class OutboxPublisher {

    private final OutboxEventRepository outboxRepository;
    private final OutboxService outboxService;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final TransactionTemplate transactionTemplate;


    public void publish() {
        List<OutboxEvent> claimed = transactionTemplate.execute(status -> {
            var events = outboxRepository.findTransfersToSend();
            for (OutboxEvent event : events) {
                event.setStatus(OutboxEventStatus.PROCESSING);
                event.setAttemptCount(event.getAttemptCount() + 1);
                event.setNextRetryAt(Instant.now().plusSeconds(60));
            }
            return events;
        });

        if (claimed == null || claimed.isEmpty()) {
            return;
        }

        log.info("Начинаем публикацию событий: count={}", claimed.size());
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
