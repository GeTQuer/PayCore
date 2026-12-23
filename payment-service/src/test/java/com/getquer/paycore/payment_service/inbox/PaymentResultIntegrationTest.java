package com.getquer.paycore.payment_service.inbox;

import com.getquer.paycore.payment_service.TestcontainersConfiguration;
import com.getquer.paycore.payment_service.account.enums.AccountStatus;
import com.getquer.paycore.payment_service.account.service.AccountService;
import com.getquer.paycore.contracts.Currency;
import com.getquer.paycore.payment_service.inbox.entity.InboxEvent;
import com.getquer.paycore.payment_service.inbox.enums.InboxEventStatus;
import com.getquer.paycore.payment_service.inbox.processor.InboxProcessor;
import com.getquer.paycore.payment_service.inbox.processor.InboxRetryWorker;
import com.getquer.paycore.payment_service.inbox.repository.InboxEventRepository;
import com.getquer.paycore.contracts.OperationType;
import com.getquer.paycore.contracts.PaymentCommandMessage;
import com.getquer.paycore.payment_service.outbox.OutboxScheduler;
import com.getquer.paycore.contracts.PaymentResultStatus;
import com.getquer.paycore.payment_service.outbox.repository.OutboxRepository;
import com.getquer.paycore.payment_service.testing.AccountFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@MockitoBean(types = {InboxRetryWorker.class, OutboxScheduler.class})
class PaymentResultIntegrationTest {

    @Autowired private AccountFixtures fixtures;
    @Autowired private AccountService accounts;
    @Autowired private InboxEventRepository inbox;
    @Autowired private InboxProcessor processor;
    @Autowired private OutboxRepository outbox;
    @Autowired private ObjectMapper mapper;

    @BeforeEach
    void setUp() {
        fixtures.clear();
    }

    @ParameterizedTest
    @CsvSource({
            "RUB, PROCESSED, SUCCESS, ,                 990, 10",
            "USD, FAILED,    FAILED,  CURRENCY_MISMATCH, 1000, 0"
    })
    void duplicateTransferProducesOneFinalResult(Currency recipientCurrency, InboxEventStatus inboxStatus,
                                                 PaymentResultStatus resultStatus, String errorCode,
                                                 BigDecimal senderBalance, BigDecimal recipientBalance) {
        var sender = fixtures.activeRub1000();
        var recipient = recipientCurrency == Currency.RUB ? fixtures.activeRubZero() : fixtures.activeUsd();
        var message = new PaymentCommandMessage(UUID.randomUUID(), UUID.randomUUID(), OperationType.TRANSFER,
                sender.getUuid(), recipient.getUuid(), BigDecimal.TEN, Currency.RUB, Instant.now());
        save(message);
        processor.process(message);
        processor.process(message);

        var processed = inbox.findByEventId(message.eventId()).orElseThrow();
        assertThat(processed.getStatus()).isEqualTo(inboxStatus);
        assertThat(processed.getAttemptCount()).isOne();
        assertThat(processed.getNextRetryAt()).isNull();
        assertThat(accounts.findAccountByUUID(sender.getUuid()).balance()).isEqualByComparingTo(senderBalance);
        assertThat(accounts.findAccountByUUID(recipient.getUuid()).balance()).isEqualByComparingTo(recipientBalance);

        var result = outbox.findByOperationId(message.operationId()).orElseThrow();
        assertThat(result.getEventId()).isEqualTo(message.eventId());
        assertThat(result.getStatus()).isEqualTo(resultStatus);
        assertThat(result.getErrorCode()).isEqualTo(errorCode);
        assertThat(result.getOperationType()).isEqualTo(OperationType.TRANSFER);
        assertThat(result.getSenderOwnerId()).isEqualTo(sender.getOwnerId());
        assertThat(result.getRecipientOwnerId()).isEqualTo(recipient.getOwnerId());
        assertThat(result.getAmount()).isEqualByComparingTo(message.amount());
        assertThat(result.getCurrency()).isEqualTo(message.currency());
    }

    @ParameterizedTest
    @CsvSource({
            "WITHDRAW, ACTIVE,  INSUFFICIENT_FUNDS",
            "WITHDRAW, BLOCKED, ACCOUNT_NOT_ACTIVE",
            "DEPOSIT,  BLOCKED, ACCOUNT_NOT_ACTIVE"
    })
    void rejectsOperationOnFirstAttempt(OperationType type, AccountStatus status, String code) {
        var account = fixtures.create(BigDecimal.ZERO, Currency.RUB, status);
        var message = new PaymentCommandMessage(UUID.randomUUID(), UUID.randomUUID(), type,
                type == OperationType.WITHDRAW ? account.getUuid() : null,
                type == OperationType.DEPOSIT ? account.getUuid() : null,
                BigDecimal.TEN, Currency.RUB, Instant.now());

        assertRejected(message, code);
        assertThat(accounts.findAccountByUUID(account.getUuid()).balance()).isZero();
    }

    @Test
    void rollsBackDebitWhenCreditExceedsBalanceLimit() {
        var sender = fixtures.activeRub1000();
        var recipient = fixtures.create(new BigDecimal("99999999999999999.99"), Currency.RUB, AccountStatus.ACTIVE);
        var message = new PaymentCommandMessage(UUID.randomUUID(), UUID.randomUUID(), OperationType.TRANSFER,
                sender.getUuid(), recipient.getUuid(), BigDecimal.TEN, Currency.RUB, Instant.now());

        assertRejected(message, "BALANCE_LIMIT_EXCEEDED");
        assertThat(accounts.findAccountByUUID(sender.getUuid()).balance()).isEqualByComparingTo(sender.getBalance());
        assertThat(accounts.findAccountByUUID(recipient.getUuid()).balance()).isEqualByComparingTo(recipient.getBalance());
    }

    @Test
    void rejectsConflictingEventWithoutReplacingSuccessfulResult() {
        var account = fixtures.activeRubZero();
        var first = new PaymentCommandMessage(UUID.randomUUID(), UUID.randomUUID(), OperationType.DEPOSIT,
                null, account.getUuid(), BigDecimal.TEN, Currency.RUB, Instant.now());
        var conflict = new PaymentCommandMessage(UUID.randomUUID(), first.operationId(), OperationType.DEPOSIT,
                null, account.getUuid(), BigDecimal.ONE, Currency.RUB, Instant.now());
        save(first);
        processor.process(first);
        save(conflict);
        processor.process(conflict);

        assertThat(inbox.findByEventId(conflict.eventId()).orElseThrow().getStatus()).isEqualTo(InboxEventStatus.FAILED);
        var result = outbox.findByOperationId(first.operationId()).orElseThrow();
        assertThat(result.getStatus()).isEqualTo(PaymentResultStatus.SUCCESS);
        assertThat(result.getEventId()).isEqualTo(first.eventId());
        assertThat(accounts.findAccountByUUID(account.getUuid()).balance()).isEqualByComparingTo(BigDecimal.TEN);
    }

    private void assertRejected(PaymentCommandMessage message, String code) {
        save(message);
        processor.process(message);

        var failed = inbox.findByEventId(message.eventId()).orElseThrow();
        assertThat(failed.getStatus()).isEqualTo(InboxEventStatus.FAILED);
        assertThat(failed.getAttemptCount()).isOne();
        assertThat(failed.getNextRetryAt()).isNull();
        var result = outbox.findByOperationId(message.operationId()).orElseThrow();
        assertThat(result.getStatus()).isEqualTo(PaymentResultStatus.FAILED);
        assertThat(result.getErrorCode()).isEqualTo(code);
    }

    private void save(PaymentCommandMessage message) {
        var event = InboxEvent.builder()
                .eventId(message.eventId())
                .operationId(message.operationId())
                .topic("payment-commands")
                .payload(mapper.writeValueAsString(message))
                .build();
        assertThat(inbox.saveIfAbsent(event)).isOne();
    }
}
