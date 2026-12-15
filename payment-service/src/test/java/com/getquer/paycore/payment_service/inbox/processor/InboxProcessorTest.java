package com.getquer.paycore.payment_service.inbox.processor;

import com.getquer.paycore.payment_service.account.exceptions.CurrencyMismatchException;
import com.getquer.paycore.payment_service.common.enums.Currency;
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
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;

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
            UUID.randomUUID(), null, BigDecimal.TEN, Currency.RUB, Instant.now());

    private InboxProcessor processor;

    @BeforeEach
    void setUp() {
        processor = new InboxProcessor(executionService, new InboxFailureService(eventRepository, outboxService));
    }

    @Test
    void recordsOneFailureAndLeavesPendingEventForRetry() {
        doThrow(new IllegalStateException("Payment failed")).when(executionService).execute(message);
        when(eventRepository.recordFailure(message.eventId(), "Payment failed", false))
                .thenReturn(Optional.of(InboxEventStatus.PENDING));

        processor.process(message);

        verify(eventRepository).recordFailure(message.eventId(), "Payment failed", false);
        verifyNoMoreInteractions(eventRepository);
        verifyNoInteractions(outboxService);
    }

    @Test
    void recordsOneFailureAndRegistersFinalResultWhenRetryLimitIsReached() {
        doThrow(new IllegalStateException("Payment failed")).when(executionService).execute(message);
        when(eventRepository.recordFailure(message.eventId(), "Payment failed", false))
                .thenReturn(Optional.of(InboxEventStatus.FAILED));

        processor.process(message);

        var calls = inOrder(executionService, eventRepository, outboxService);
        calls.verify(executionService).execute(message);
        calls.verify(eventRepository).recordFailure(message.eventId(), "Payment failed", false);
        calls.verify(outboxService).registerEvent(message.eventId(), message.operationId(), "FAILED", "PAYMENT_FAILED");
        verifyNoMoreInteractions(eventRepository, outboxService);
    }

    @Test
    void publishesCurrencyMismatchOnFirstFailure() {
        var transfer = new PaymentCommandMessage(UUID.randomUUID(), UUID.randomUUID(), OperationType.TRANSFER,
                UUID.randomUUID(), UUID.randomUUID(), BigDecimal.TEN, Currency.RUB, Instant.now());
        var error = new CurrencyMismatchException();
        doThrow(error).when(executionService).execute(transfer);
        when(eventRepository.recordFailure(transfer.eventId(), error.getMessage(), true))
                .thenReturn(Optional.of(InboxEventStatus.FAILED));

        processor.process(transfer);

        verify(outboxService).registerEvent(transfer.eventId(), transfer.operationId(), "FAILED", "CURRENCY_MISMATCH");
    }

    @Test
    void leavesRetryCounterUntouchedWhenDatabaseIsUnavailable() {
        doThrow(new DataAccessResourceFailureException("Database unavailable"))
                .when(executionService).execute(message);

        processor.process(message);

        verifyNoInteractions(eventRepository, outboxService);
    }

    @Test
    void lockFailureDoesNotConsumeAnAttempt() {
        doThrow(new CannotAcquireLockException("busy")).when(executionService).execute(message);
        processor.process(message);
        verifyNoInteractions(eventRepository, outboxService);
    }

    @Test
    void constraintViolationIsFinalAndDoesNotExposeSqlToConsumers() {
        var error = new DataIntegrityViolationException("constraint details");
        doThrow(error).when(executionService).execute(message);
        when(eventRepository.recordFailure(message.eventId(), error.getMessage(), true))
                .thenReturn(Optional.of(InboxEventStatus.FAILED));

        processor.process(message);

        verify(outboxService).registerEvent(message.eventId(), message.operationId(), "FAILED", "DATA_INTEGRITY_VIOLATION");
    }
}
