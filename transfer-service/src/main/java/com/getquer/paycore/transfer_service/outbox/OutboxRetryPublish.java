package com.getquer.paycore.transfer_service.outbox;

import com.getquer.paycore.transfer_service.entity.OutboxEvent;
import com.getquer.paycore.transfer_service.outbox.events.OutboxFailedEvent;
import com.getquer.paycore.transfer_service.outbox.events.OutboxPublishedEvent;
import com.getquer.paycore.transfer_service.repository.OutboxEventRepository;
import com.getquer.paycore.transfer_service.status.OutboxEventStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Slf4j
@Service
@RequiredArgsConstructor
public class OutboxRetryPublish {
    private static final int MAX_ATTEMPTS = 5;

    private final OutboxEventRepository outboxRepository;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ApplicationEventPublisher publisher;

    @Transactional
    public void publishRetries() {
        var events = outboxRepository.findRetryTransfersToSend();
        if (events.isEmpty()) {
            return;
        }

        log.info("Начинаем повторную публикацию событий: count={}", events.size());
        for (OutboxEvent event : events) {
            event.setStatus(OutboxEventStatus.PROCESSING);
            event.setAttemptCount(event.getAttemptCount() + 1);
            try {
                kafkaTemplate.send(
                        event.getTopic(),
                        event.getOperationId().toString(),
                        event.getPayload()
                ).get(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            } catch (ExecutionException | TimeoutException | RuntimeException e) {
                event.setLastError(e.toString());
                if (event.getAttemptCount() >= MAX_ATTEMPTS) {
                    event.setStatus(OutboxEventStatus.FAILED);
                    publisher.publishEvent(new OutboxFailedEvent(
                            event.getEventId(),
                            event.getOperationId(),
                            event.getTopic(),
                            event.getLastError()
                    ));
                } else {
                    event.setStatus(OutboxEventStatus.PENDING);
                    event.setNextRetryAt(Instant.now().plusSeconds(5));
                }
                continue;
            }

            event.setStatus(OutboxEventStatus.PUBLISHED);
            event.setPublishedAt(Instant.now());
            event.setNextRetryAt(null);

            publisher.publishEvent(new OutboxPublishedEvent(
                    event.getEventId(),
                    event.getOperationId(),
                    event.getTopic()
            ));
        }
    }
}
