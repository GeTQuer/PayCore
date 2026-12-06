package com.getquer.paycore.transfer_service.outbox;

import com.getquer.paycore.transfer_service.outbox.events.OutboxPublishedEvent;
import com.getquer.paycore.transfer_service.status.OutboxEventStatus;
import com.getquer.paycore.transfer_service.entity.OutboxEvent;
import com.getquer.paycore.transfer_service.repository.OutboxEventRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Slf4j
@Service
@RequiredArgsConstructor
public class OutboxPublisher {
    private static final int MAX_ATTEMPTS = 5;

    private final OutboxEventRepository outboxRepository;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ApplicationEventPublisher publisher;

    @Transactional
    public void publish(){
        var events = outboxRepository.findTransfersToSend();
        if (!events.isEmpty()){
            log.info("Начинаем публикацию событий");
            for (OutboxEvent event: events){
                event.setStatus(OutboxEventStatus.PROCESSING);
                event.setAttemptCount(event.getAttemptCount() + 1);
                try{
                    kafkaTemplate.send(
                            event.getTopic(),
                            event.getOperationId().toString(),
                            event.getPayload()
                    ).get(5, TimeUnit.SECONDS);

                    event.setStatus(OutboxEventStatus.PUBLISHED);
                       event.setPublishedAt(Instant.now());

                    publisher.publishEvent(new OutboxPublishedEvent(
                            event.getEventId(),
                            event.getOperationId(),
                            event.getTopic())
                    );
                } catch (ExecutionException | TimeoutException e) {
                    if (event.getAttemptCount() >= MAX_ATTEMPTS) {
                        event.setStatus(OutboxEventStatus.FAILED);
                    } else {
                        event.setStatus(OutboxEventStatus.PENDING);
                        event.setNextRetryAt(Instant.now().plusSeconds(30));
                    }

                    event.setLastError(e.toString());

                }catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(e);
                }
            }
        }


    }
}
