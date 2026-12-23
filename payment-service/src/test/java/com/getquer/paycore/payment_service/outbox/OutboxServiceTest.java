package com.getquer.paycore.payment_service.outbox;

import com.getquer.paycore.contracts.PaymentResultStatus;
import com.getquer.paycore.payment_service.operation.exceptions.IdempotencyConflictException;
import com.getquer.paycore.payment_service.outbox.repository.OutboxEntity;
import com.getquer.paycore.payment_service.outbox.repository.OutboxRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OutboxServiceTest {

    @Mock
    private OutboxRepository outboxRepository;

    @InjectMocks
    private OutboxService outboxService;

    private final UUID operationId = UUID.randomUUID();
    private final UUID eventId = UUID.randomUUID();

    @Test
    void returnsNewlyRegisteredResult() {
        var inserted = OutboxEntity.builder()
                .eventId(eventId)
                .operationId(operationId)
                .status(PaymentResultStatus.SUCCESS)
                .build();
        when(outboxRepository.registerEvent(eventId, operationId, "SUCCESS", null)).thenReturn(Optional.of(inserted));

        assertThat(outboxService.registerEvent(eventId, operationId, "SUCCESS", null)).isSameAs(inserted);
        verify(outboxRepository, never()).findByOperationId(operationId);
    }

    @Test
    void returnsTheOriginalResultForADuplicateWithADifferentEventId() {
        var existing = OutboxEntity.builder()
                .eventId(eventId)
                .operationId(operationId)
                .status(PaymentResultStatus.SUCCESS)
                .publishedAt(OffsetDateTime.now())
                .build();
        UUID duplicateEventId = UUID.randomUUID();
        when(outboxRepository.registerEvent(duplicateEventId, operationId, "SUCCESS", null)).thenReturn(Optional.empty());
        when(outboxRepository.findByOperationId(operationId)).thenReturn(Optional.of(existing));

        assertThat(outboxService.registerEvent(duplicateEventId, operationId, "SUCCESS", null)).isSameAs(existing);
    }

    @Test
    void rejectsADifferentStatusForTheSameOperation() {
        var existing = OutboxEntity.builder()
                .eventId(eventId)
                .operationId(operationId)
                .status(PaymentResultStatus.FAILED)
                .build();
        UUID duplicateEventId = UUID.randomUUID();
        when(outboxRepository.registerEvent(duplicateEventId, operationId, "SUCCESS", null)).thenReturn(Optional.empty());
        when(outboxRepository.findByOperationId(operationId)).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> outboxService.registerEvent(duplicateEventId, operationId, "SUCCESS", null))
                .isInstanceOf(IdempotencyConflictException.class)
                .hasMessageContaining(operationId.toString());
    }
}
