package com.getquer.paycore.payment_service.account.service;

import com.getquer.paycore.payment_service.account.exceptions.CurrencyMismatchException;
import com.getquer.paycore.payment_service.PaymentCommand;
import com.getquer.paycore.payment_service.account.dto.AccountResponse;
import com.getquer.paycore.payment_service.account.dto.CreateAccountRequest;
import com.getquer.paycore.payment_service.account.entity.Account;
import com.getquer.paycore.payment_service.account.enums.AccountStatus;
import com.getquer.paycore.payment_service.account.enums.AccountUpdateResult;
import com.getquer.paycore.payment_service.account.exceptions.AccountNotFoundException;
import com.getquer.paycore.payment_service.account.exceptions.InvalidAmountException;
import com.getquer.paycore.payment_service.account.repository.AccountRepository;
import com.getquer.paycore.payment_service.account.service.strategy.PaymentStrategy;
import com.getquer.paycore.payment_service.common.enums.Currency;
import com.getquer.paycore.payment_service.operation.entity.PaymentOperation;
import com.getquer.paycore.payment_service.operation.enums.OperationType;
import com.getquer.paycore.payment_service.operation.exceptions.IdempotencyConflictException;
import com.getquer.paycore.payment_service.operation.exceptions.InvalidPaymentCommandException;
import com.getquer.paycore.payment_service.operation.exceptions.OperationNotFoundException;
import com.getquer.paycore.payment_service.operation.repository.PaymentOperationRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Service
@Slf4j
public class AccountService {

    private static final BigDecimal AMOUNT_LIMIT = new BigDecimal("100000000000000000");

    private final AccountRepository jdbcAccountRepository;
    private final PaymentOperationRepository jdbcPaymentOperationRepository;
    private final Map<OperationType, PaymentStrategy> strategies;

    public AccountService(
            AccountRepository jdbcAccountRepository,
            PaymentOperationRepository jdbcPaymentOperationRepository,
            List<PaymentStrategy> paymentStrategies
    ) {
        this.jdbcAccountRepository = jdbcAccountRepository;
        this.jdbcPaymentOperationRepository = jdbcPaymentOperationRepository;
        this.strategies = new EnumMap<>(OperationType.class);
        for (PaymentStrategy strategy : paymentStrategies) {
            OperationType type = strategy.getType();
            if (type == null) {
                throw new IllegalStateException("Payment strategy must declare an operation type");
            }
            if (strategies.putIfAbsent(type, strategy) != null) {
                throw new IllegalStateException("Duplicate payment strategy for " + type);
            }
        }
        for (OperationType type : OperationType.values()) {
            if (!strategies.containsKey(type)) {
                throw new IllegalStateException("Missing payment strategy for " + type);
            }
        }
    }

    public AccountResponse createAccount(CreateAccountRequest request) {
        Account account = jdbcAccountRepository.createAccount(request.ownerId(), request.currency());
        log.info("Account created: {}", account.getUuid());
        return mapToDTO(account);
    }

    public AccountResponse findAccountByUUID(UUID uuid) {
        return mapToDTO(requireAccount(uuid));
    }

    public List<AccountResponse> findAccountsByOwnerId(UUID ownerId) {
        return jdbcAccountRepository.findAccountsByOwnerId(ownerId).stream().map(this::mapToDTO).toList();
    }

    public AccountUpdateResult updateStatus(UUID uuid, AccountStatus status) {
        AccountUpdateResult result = jdbcAccountRepository.updateStatus(uuid, status);
        if (result == AccountUpdateResult.NOT_FOUND) {
            throw new AccountNotFoundException(uuid);
        }
        if (result == AccountUpdateResult.UPDATED) {
            log.info("Account {} status updated to {}", uuid, status);
        }
        return result;
    }

    public PaymentOperation findOperationById(UUID operationId) {
        return jdbcPaymentOperationRepository.findById(operationId)
                .orElseThrow(() -> new OperationNotFoundException(operationId));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PaymentOperation execute(PaymentCommand command) {
        if (command == null || command.operationId() == null || command.type() == null) {
            throw new InvalidPaymentCommandException("Payment command requires an operation ID and type");
        }
        validateAmount(command.amount());
        PaymentStrategy strategy = strategies.get(command.type());
        strategy.validate(command);

        UUID operationId = command.operationId();
        Optional<PaymentOperation> existing = jdbcPaymentOperationRepository.findById(operationId);
        if (existing.isPresent()) {
            return validateIdempotency(command, existing.get());
        }

        PaymentOperation operation = PaymentOperation.builder()
                .operationId(operationId)
                .operationType(command.type())
                .senderUuid(command.senderUuid())
                .recipientUuid(command.recipientUuid())
                .amount(command.amount())
                .currency(resolveCurrency(command))
                .build();
        if (!jdbcPaymentOperationRepository.registerOperation(operation)) {
            return validateIdempotency(command, requireRegisteredOperation(operationId));
        }

        strategy.execute(command);
        return requireRegisteredOperation(operationId);
    }

    private PaymentOperation requireRegisteredOperation(UUID operationId) {
        return jdbcPaymentOperationRepository.findById(operationId)
                .orElseThrow(() -> new IllegalStateException("Registered operation is missing: " + operationId));
    }

    private PaymentOperation validateIdempotency(PaymentCommand command, PaymentOperation existing) {
        if (command.type() != existing.getOperationType()
                || (command.currency() != null && command.currency() != existing.getCurrency())
                || !Objects.equals(command.senderUuid(), existing.getSenderUuid())
                || !Objects.equals(command.recipientUuid(), existing.getRecipientUuid())
                || command.amount().compareTo(existing.getAmount()) != 0) {
            log.warn("Idempotency conflict for operation {}", command.operationId());
            throw new IdempotencyConflictException(command.operationId());
        }
        log.debug("Replaying stored payment operation {}", command.operationId());
        return existing;
    }

    private Currency resolveCurrency(PaymentCommand command) {
        UUID accountId = command.senderUuid() != null ? command.senderUuid() : command.recipientUuid();
        Currency currency = requireAccount(accountId).getCurrency();
        if (command.currency() != null && command.currency() != currency) {
            throw new CurrencyMismatchException();
        }
        if (command.type() == OperationType.TRANSFER
                && requireAccount(command.recipientUuid()).getCurrency() != currency) {
            throw new CurrencyMismatchException();
        }
        return currency;
    }

    private Account requireAccount(UUID uuid) {
        return jdbcAccountRepository.findAccountByUUID(uuid)
                .orElseThrow(() -> new AccountNotFoundException(uuid));
    }

    private void validateAmount(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0 || amount.compareTo(AMOUNT_LIMIT) >= 0
                || amount.stripTrailingZeros().scale() > 2) {
            throw new InvalidAmountException();
        }
    }

    private AccountResponse mapToDTO(Account account) {
        return new AccountResponse(account.getUuid(), account.getOwnerId(), account.getBalance(),
                account.getCurrency(), account.getStatus(), account.getCreatedAt(), account.getUpdatedAt());
    }
}
