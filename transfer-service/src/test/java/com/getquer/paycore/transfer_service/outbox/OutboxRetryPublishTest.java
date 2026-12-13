package com.getquer.paycore.transfer_service.outbox;

import com.getquer.paycore.transfer_service.entity.OutboxEvent;
import com.getquer.paycore.transfer_service.outbox.events.OutboxPublishedEvent;
import com.getquer.paycore.transfer_service.repository.OutboxEventRepository;
import com.getquer.paycore.transfer_service.status.OutboxEventStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.support.TransactionCallback;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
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

    private OutboxRetryPublish outboxRetryPublish;

    @BeforeEach
    void setUp() {
        TransactionTemplate transactions = mock(TransactionTemplate.class);
        when(transactions.execute(any())).thenAnswer(invocation -> {
            TransactionCallback<?> callback = invocation.getArgument(0);
            return callback.doInTransaction(null);
        });
        var service = new OutboxService(outboxRepository, new tools.jackson.databind.ObjectMapper(), publisher);
        outboxRetryPublish = new OutboxRetryPublish(outboxRepository, kafkaTemplate, service, transactions);
    }

    private void stubCurrentClaim(OutboxEvent event) {
        when(outboxRepository.findClaimForUpdate(eq(event.getEventId()), any(java.time.Instant.class)))
                .thenAnswer(invocation -> {
                    assertEquals(event.getNextRetryAt(), invocation.getArgument(1, java.time.Instant.class));
                    assertEquals(0, event.getNextRetryAt().getNano() % 1000);
                    return Optional.of(event);
                });
    }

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

        stubCurrentClaim(event);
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
    void publishRetriesSchedulesAnotherRetryAfterFifthFailure() {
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

        stubCurrentClaim(event);
        when(outboxRepository.findRetryTransfersToSend()).thenReturn(List.of(event));
        CompletableFuture<SendResult<String, String>> failedFuture = new CompletableFuture<>();
        failedFuture.completeExceptionally(new ExecutionException("kafka down", new RuntimeException()));
        when(kafkaTemplate.send("payment-commands", opId.toString(), "{}")).thenReturn(failedFuture);

        outboxRetryPublish.publishRetries();

        assertEquals(OutboxEventStatus.PENDING, event.getStatus());
        assertEquals(5, event.getAttemptCount());
        assertNotNull(event.getLastError());
        assertNotNull(event.getNextRetryAt());
        verifyNoInteractions(publisher);
    }
}
