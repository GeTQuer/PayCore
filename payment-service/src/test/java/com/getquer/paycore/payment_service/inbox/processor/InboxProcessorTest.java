package com.getquer.paycore.payment_service.inbox.processor;

import com.getquer.paycore.payment_service.inbox.PaymentCommandMessage;
import com.getquer.paycore.payment_service.inbox.enums.InboxEventStatus;
import com.getquer.paycore.payment_service.inbox.repository.InboxEventRepository;
import com.getquer.paycore.payment_service.inbox.service.InboxFailureService;
import com.getquer.paycore.payment_service.operation.enums.OperationType;
import com.getquer.paycore.payment_service.outbox.OutboxService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InboxProcessorTest {

    @Mock
    private InboxExecutionService executionService;
    @Mock
    private InboxEventRepository eventRepository;
    @Mock
    private OutboxService outboxService;

    private final PaymentCommandMessage message = new PaymentCommandMessage(
            UUID.randomUUID(), UUID.randomUUID(), OperationType.WITHDRAW,
            UUID.randomUUID(), null, BigDecimal.TEN, Instant.now());

    private InboxProcessor processor;

    @BeforeEach
    void setUp() {
        processor = new InboxProcessor(executionService, new InboxFailureService(eventRepository, outboxService));
    }

    @Test
    void recordsOneFailureAndLeavesPendingEventForRetry() {
        doThrow(new IllegalStateException("Payment failed")).when(executionService).execute(message);
        when(eventRepository.shouldRetry(message.eventId(), "Payment failed"))
                .thenReturn(Optional.of(InboxEventStatus.PENDING));

        processor.process(message);

        verify(eventRepository).shouldRetry(message.eventId(), "Payment failed");
        verifyNoMoreInteractions(eventRepository);
        verifyNoInteractions(outboxService);
    }

    @Test
    void recordsOneFailureAndRegistersFinalResultWhenRetryLimitIsReached() {
        doThrow(new IllegalStateException("Payment failed")).when(executionService).execute(message);
        when(eventRepository.shouldRetry(message.eventId(), "Payment failed"))
                .thenReturn(Optional.of(InboxEventStatus.FAILED));

        processor.process(message);

        var calls = inOrder(executionService, eventRepository, outboxService);
        calls.verify(executionService).execute(message);
        calls.verify(eventRepository).shouldRetry(message.eventId(), "Payment failed");
        calls.verify(outboxService).registerEvent(message.eventId(), message.operationId(), "FAILED");
        verifyNoMoreInteractions(eventRepository, outboxService);
    }

    @Test
    void leavesRetryCounterUntouchedWhenDatabaseIsUnavailable() {
        doThrow(new DataAccessResourceFailureException("Database unavailable"))
                .when(executionService).execute(message);

        processor.process(message);

        verifyNoInteractions(eventRepository, outboxService);
    }
}
