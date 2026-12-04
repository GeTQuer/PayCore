package com.getquer.paycore.transfer_service.outbox;

import com.getquer.paycore.transfer_service.entity.OutboxEvent;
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

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OutboxPublisherTest {

    @Mock
    private OutboxEventRepository outboxRepository;

    @Mock
    private KafkaTemplate<String, String> kafkaTemplate;

    @Mock
    private ApplicationEventPublisher publisher;

    @InjectMocks
    private OutboxPublisher outboxPublisher;

    @Test
    void publishDoesNothingWhenNoEventsPending() {
        when(outboxRepository.findTransfersToSend()).thenReturn(List.of());

        outboxPublisher.publish();

        verifyNoInteractions(kafkaTemplate);
    }

    @Test
    void publishMarksEventPublishedOnKafkaSuccess() {
        UUID opId = UUID.randomUUID();
        OutboxEvent event = OutboxEvent.builder()
                .eventId(UUID.randomUUID())
                .operationId(opId)
                .topic("payment-commands")
                .payload("{\"ok\":true}")
                .status(OutboxEventStatus.PENDING)
                .attemptCount(0)
                .build();

        when(outboxRepository.findTransfersToSend()).thenReturn(List.of(event));
        CompletableFuture<SendResult<String, String>> future = CompletableFuture.completedFuture(null);
        when(kafkaTemplate.send("payment-commands", opId.toString(), "{\"ok\":true}")).thenReturn(future);

        outboxPublisher.publish();

        assertEquals(OutboxEventStatus.PUBLISHED, event.getStatus());
        assertEquals(1, event.getAttemptCount());
        assertNotNull(event.getPublishedAt());
        verify(publisher).publishEvent(new OutboxPublishedEvent(event.getEventId(), opId, "payment-commands"));
    }

    @Test
    void publishSchedulesRetryWhenKafkaFailsAndAttemptsBelowMax() {
        UUID opId = UUID.randomUUID();
        OutboxEvent event = OutboxEvent.builder()
                .eventId(UUID.randomUUID())
                .operationId(opId)
                .topic("payment-commands")
                .payload("{}")
                .status(OutboxEventStatus.PENDING)
                .attemptCount(0)
                .build();

        when(outboxRepository.findTransfersToSend()).thenReturn(List.of(event));
        CompletableFuture<SendResult<String, String>> failedFuture = new CompletableFuture<>();
        failedFuture.completeExceptionally(new ExecutionException("kafka down", new RuntimeException()));
        when(kafkaTemplate.send("payment-commands", opId.toString(), "{}")).thenReturn(failedFuture);

        outboxPublisher.publish();

        assertEquals(OutboxEventStatus.PENDING, event.getStatus());
        assertEquals(1, event.getAttemptCount());
        assertNotNull(event.getNextRetryAt());
        assertNotNull(event.getLastError());
    }

    @Test
    void publishMarksEventFailedWhenMaxAttemptsReached() {
        UUID opId = UUID.randomUUID();
        OutboxEvent event = OutboxEvent.builder()
                .eventId(UUID.randomUUID())
                .operationId(opId)
                .topic("payment-commands")
                .payload("{}")
                .status(OutboxEventStatus.PENDING)
                .attemptCount(4)
                .build();

        when(outboxRepository.findTransfersToSend()).thenReturn(List.of(event));
        CompletableFuture<SendResult<String, String>> failedFuture = new CompletableFuture<>();
        failedFuture.completeExceptionally(new ExecutionException("kafka down", new RuntimeException()));
        when(kafkaTemplate.send("payment-commands", opId.toString(), "{}")).thenReturn(failedFuture);

        outboxPublisher.publish();

        assertEquals(OutboxEventStatus.FAILED, event.getStatus());
        assertEquals(5, event.getAttemptCount());
    }
}
