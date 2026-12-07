package com.getquer.paycore.transfer_service.outbox;

import com.getquer.paycore.transfer_service.entity.OutboxEvent;
import com.getquer.paycore.transfer_service.outbox.events.OutboxFailedEvent;
import com.getquer.paycore.transfer_service.outbox.events.OutboxPublishedEvent;
import com.getquer.paycore.transfer_service.repository.OutboxEventRepository;
import com.getquer.paycore.transfer_service.status.OutboxEventStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OutboxRetryPublishTest {

    @Mock
    private OutboxEventRepository outboxRepository;

    @Mock
    private KafkaTemplate<String, String> kafkaTemplate;

    @Mock
    private ApplicationEventPublisher publisher;

    @InjectMocks
    private OutboxRetryPublish outboxRetryPublish;

    @Test
    void publishRetriesMarksEventPublishedAndEmitsPublishedEvent() {
        UUID opId = UUID.randomUUID();
        OutboxEvent event = OutboxEvent.builder()
                .eventId(UUID.randomUUID())
                .operationId(opId)
                .topic("payment-commands")
                .payload("{}")
                .status(OutboxEventStatus.PENDING)
                .attemptCount(1)
                .nextRetryAt(Instant.now().minusSeconds(1))
                .build();

        when(outboxRepository.findRetryTransfersToSend()).thenReturn(List.of(event));
        when(kafkaTemplate.send("payment-commands", opId.toString(), "{}"))
                .thenReturn(CompletableFuture.completedFuture(null));

        outboxRetryPublish.publishRetries();

        assertEquals(OutboxEventStatus.PUBLISHED, event.getStatus());
        assertEquals(2, event.getAttemptCount());
        assertNotNull(event.getPublishedAt());
        assertNull(event.getNextRetryAt());
        verify(publisher).publishEvent(new OutboxPublishedEvent(event.getEventId(), opId, "payment-commands"));
    }

    @Test
    void publishRetriesMarksEventFailedAndEmitsFailedEventWhenMaxAttemptsReached() {
        UUID opId = UUID.randomUUID();
        OutboxEvent event = OutboxEvent.builder()
                .eventId(UUID.randomUUID())
                .operationId(opId)
                .topic("payment-commands")
                .payload("{}")
                .status(OutboxEventStatus.PENDING)
                .attemptCount(4)
                .nextRetryAt(Instant.now().minusSeconds(1))
                .build();

        when(outboxRepository.findRetryTransfersToSend()).thenReturn(List.of(event));
        CompletableFuture<SendResult<String, String>> failedFuture = new CompletableFuture<>();
        failedFuture.completeExceptionally(new ExecutionException("kafka down", new RuntimeException()));
        when(kafkaTemplate.send("payment-commands", opId.toString(), "{}")).thenReturn(failedFuture);

        outboxRetryPublish.publishRetries();

        assertEquals(OutboxEventStatus.FAILED, event.getStatus());
        assertEquals(5, event.getAttemptCount());
        assertNotNull(event.getLastError());
        verify(publisher).publishEvent(new OutboxFailedEvent(
                event.getEventId(), opId, "payment-commands", event.getLastError()));
    }
}
