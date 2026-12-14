package com.getquer.paycore.payment_service.inbox.service;

import com.getquer.paycore.payment_service.account.exceptions.CurrencyMismatchException;
import com.getquer.paycore.payment_service.account.exceptions.AccountNotFoundException;
import com.getquer.paycore.payment_service.account.exceptions.InsufficientFundsException;
import com.getquer.paycore.payment_service.account.exceptions.AccountNotActiveException;
import com.getquer.paycore.payment_service.account.exceptions.InvalidAmountException;
import com.getquer.paycore.payment_service.account.exceptions.SelfTransferException;
import com.getquer.paycore.payment_service.operation.exceptions.IdempotencyConflictException;
import com.getquer.paycore.payment_service.operation.exceptions.InvalidPaymentCommandException;
import com.getquer.paycore.payment_service.inbox.PaymentCommandMessage;
import com.getquer.paycore.payment_service.inbox.enums.InboxEventStatus;
import com.getquer.paycore.payment_service.inbox.repository.InboxEventRepository;
import com.getquer.paycore.payment_service.outbox.OutboxService;
import com.getquer.paycore.payment_service.outbox.PaymentResultStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
@RequiredArgsConstructor
public class InboxFailureService {

    private final InboxEventRepository eventRepository;
    private final OutboxService outboxService;

    @Transactional
    public Optional<InboxEventStatus> recordFailure(
            PaymentCommandMessage message, Exception error
    ) {
        boolean permanent = error instanceof CurrencyMismatchException;
        var status = eventRepository.recordFailure(message.eventId(), error.getMessage(), permanent);

        if (status.orElse(null) == InboxEventStatus.FAILED) {
            outboxService.registerEvent(
                    message.eventId(),
                    message.operationId(),
                    PaymentResultStatus.FAILED.name(),
                    errorCode(error)
            );
        }

        return status;
    }
    private static String errorCode(Exception error) {
        return switch (error) {
            case CurrencyMismatchException ignored -> "CURRENCY_MISMATCH";
            case AccountNotFoundException ignored -> "ACCOUNT_NOT_FOUND";
            case InsufficientFundsException ignored -> "INSUFFICIENT_FUNDS";
            case AccountNotActiveException ignored -> "ACCOUNT_NOT_ACTIVE";
            case InvalidAmountException ignored -> "INVALID_AMOUNT";
            case SelfTransferException ignored -> "SELF_TRANSFER";
            case IdempotencyConflictException ignored -> "IDEMPOTENCY_CONFLICT";
            case InvalidPaymentCommandException ignored -> "INVALID_COMMAND";
            default -> "PAYMENT_FAILED";
        };
    }
}
