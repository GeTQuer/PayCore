package com.getquer.paycore.payment_service.account.service;

import com.getquer.paycore.payment_service.PaymentCommand;
import com.getquer.paycore.payment_service.account.dto.CreateAccountRequest;
import com.getquer.paycore.payment_service.account.entity.Account;
import com.getquer.paycore.payment_service.account.enums.AccountStatus;
import com.getquer.paycore.payment_service.account.enums.AccountUpdateResult;
import com.getquer.paycore.payment_service.account.exceptions.AccountNotFoundException;
import com.getquer.paycore.payment_service.account.exceptions.CurrencyMismatchException;
import com.getquer.paycore.payment_service.account.exceptions.InvalidAmountException;
import com.getquer.paycore.payment_service.account.repository.JdbcAccountRepository;
import com.getquer.paycore.payment_service.account.service.strategy.PaymentStrategy;
import com.getquer.paycore.payment_service.common.enums.Currency;
import com.getquer.paycore.payment_service.operation.entity.PaymentOperation;
import com.getquer.paycore.payment_service.operation.enums.OperationType;
import com.getquer.paycore.payment_service.operation.exceptions.IdempotencyConflictException;
import com.getquer.paycore.payment_service.operation.exceptions.InvalidPaymentCommandException;
import com.getquer.paycore.payment_service.operation.exceptions.OperationNotFoundException;
import com.getquer.paycore.payment_service.operation.repository.JdbcPaymentOperationRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.EnumMap;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AccountServiceTest {

    private final JdbcAccountRepository accounts = mock(JdbcAccountRepository.class);
    private final JdbcPaymentOperationRepository operations = mock(JdbcPaymentOperationRepository.class);
    private final EnumMap<OperationType, PaymentStrategy> strategies = new EnumMap<>(OperationType.class);
    private final UUID operationId = UUID.randomUUID();
    private final UUID sender = UUID.randomUUID();
    private final UUID recipient = UUID.randomUUID();
    private final UUID owner = UUID.randomUUID();
    private final OffsetDateTime now = OffsetDateTime.now();
    private final AccountService service;

    AccountServiceTest() {
        for (OperationType type : OperationType.values()) {
            PaymentStrategy strategy = mock(PaymentStrategy.class);
            when(strategy.getType()).thenReturn(type);
            strategies.put(type, strategy);
        }
        service = new AccountService(accounts, operations, List.copyOf(strategies.values()));
    }

    @Test
    void rejectsDuplicateAndMissingStrategies() {
        var deposit = strategies.get(OperationType.DEPOSIT);
        assertThatThrownBy(() -> new AccountService(accounts, operations, List.of(deposit, deposit)))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("Duplicate payment strategy for DEPOSIT");
        assertThatThrownBy(() -> new AccountService(accounts, operations, List.of(deposit)))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("Missing payment strategy for WITHDRAW");
    }

    @ParameterizedTest
    @EnumSource(OperationType.class)
    void validatesThenRegistersAndExecutesSelectedStrategy(OperationType type) {
        PaymentCommand command = command(type, new BigDecimal("1.2300"));
        PaymentOperation stored = stored(command, new BigDecimal("1.23"));
        UUID currencyAccount = type == OperationType.DEPOSIT ? recipient : sender;
        when(accounts.findAccountByUUID(currencyAccount)).thenReturn(Optional.of(account(currencyAccount)));
        if (type == OperationType.TRANSFER) {
            when(accounts.findAccountByUUID(recipient)).thenReturn(Optional.of(account(recipient)));
        }
        when(operations.findById(operationId)).thenReturn(Optional.empty()).thenReturn(Optional.of(stored));
        when(operations.registerOperation(any())).thenReturn(true);

        assertThat(service.execute(command)).isSameAs(stored);

        PaymentStrategy strategy = strategies.get(type);
        InOrder order = inOrder(strategy, operations, accounts);
        ArgumentCaptor<PaymentOperation> registration = ArgumentCaptor.forClass(PaymentOperation.class);
        order.verify(strategy).validate(command);
        order.verify(operations).findById(operationId);
        order.verify(accounts).findAccountByUUID(currencyAccount);
        order.verify(operations).registerOperation(registration.capture());
        order.verify(strategy).execute(command);
        order.verify(operations).findById(operationId);
        assertThat(registration.getValue()).usingRecursiveComparison().ignoringFields("createdAt", "amount")
                .isEqualTo(stored);
        assertThat(registration.getValue().getAmount()).isEqualByComparingTo("1.23");
        strategies.values().stream().filter(candidate -> candidate != strategy)
                .forEach(candidate -> verify(candidate, never()).execute(any()));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"0", "-1", "0.001", "1.001", "100000000000000000", "1E+30"})
    void rejectsInvalidAmountsBeforeAccessingDatabase(String rawAmount) {
        BigDecimal amount = rawAmount == null ? null : new BigDecimal(rawAmount);
        assertThatThrownBy(() -> service.execute(command(OperationType.DEPOSIT, amount)))
                .isInstanceOf(InvalidAmountException.class);
        verifyNoInteractions(accounts, operations);
    }

    @Test
    void rejectsMissingCommandMetadata() {
        assertThatThrownBy(() -> service.execute(null)).isInstanceOf(InvalidPaymentCommandException.class);
        assertThatThrownBy(() -> service.execute(new PaymentCommand(null, OperationType.DEPOSIT, null, recipient, BigDecimal.ONE)))
                .isInstanceOf(InvalidPaymentCommandException.class);
        assertThatThrownBy(() -> service.execute(new PaymentCommand(operationId, null, null, recipient, BigDecimal.ONE)))
                .isInstanceOf(InvalidPaymentCommandException.class);
        verifyNoInteractions(accounts, operations);
    }

    @Test
    void replaysStoredOperationWithoutCheckingAccountState() {
        PaymentCommand command = command(OperationType.WITHDRAW, new BigDecimal("99999999999999999.9900"));
        PaymentOperation stored = stored(command, new BigDecimal("99999999999999999.99"));
        when(operations.findById(operationId)).thenReturn(Optional.of(stored));

        assertThat(service.execute(command)).isSameAs(stored);
        verifyNoInteractions(accounts);
        verify(operations, never()).registerOperation(any());
        verify(strategies.get(command.type()), never()).execute(any());
    }

    @Test
    void rejectsChangedTypeParticipantsOrAmountForExistingId() {
        PaymentCommand command = command(OperationType.TRANSFER, BigDecimal.ONE);
        when(operations.findById(operationId)).thenReturn(Optional.of(stored(command, BigDecimal.ONE)));
        for (PaymentCommand changed : List.of(
                command(OperationType.WITHDRAW, BigDecimal.ONE),
                new PaymentCommand(operationId, command.type(), recipient, sender, BigDecimal.ONE),
                command(OperationType.TRANSFER, BigDecimal.TWO))) {
            assertThatThrownBy(() -> service.execute(changed)).isInstanceOf(IdempotencyConflictException.class);
        }
        verifyNoInteractions(accounts);
        verify(operations, never()).registerOperation(any());
    }

    @Test
    void returnsWinnerWhenRegistrationFindsAConcurrentDuplicate() {
        PaymentCommand command = command(OperationType.DEPOSIT, BigDecimal.ONE);
        PaymentOperation stored = stored(command, new BigDecimal("1.00"));
        when(accounts.findAccountByUUID(recipient)).thenReturn(Optional.of(account(recipient)));
        when(operations.findById(operationId)).thenReturn(Optional.empty()).thenReturn(Optional.of(stored));
        when(operations.registerOperation(any())).thenReturn(false);

        assertThat(service.execute(command)).isSameAs(stored);
        verify(strategies.get(command.type()), never()).execute(any());
    }

    @Test
    void checksWinnerPayloadWhenRegistrationFindsAConcurrentDuplicate() {
        PaymentCommand command = command(OperationType.DEPOSIT, BigDecimal.ONE);
        when(accounts.findAccountByUUID(recipient)).thenReturn(Optional.of(account(recipient)));
        when(operations.findById(operationId)).thenReturn(Optional.empty())
                .thenReturn(Optional.of(stored(command, BigDecimal.TWO)));
        when(operations.registerOperation(any())).thenReturn(false);

        assertThatThrownBy(() -> service.execute(command)).isInstanceOf(IdempotencyConflictException.class);
        verify(strategies.get(command.type()), never()).execute(any());
    }

    @Test
    void reportsMissingTransferRecipientBeforeRegisteringForeignKeys() {
        PaymentCommand command = command(OperationType.TRANSFER, BigDecimal.ONE);
        when(accounts.findAccountByUUID(sender)).thenReturn(Optional.of(account(sender)));

        assertThatThrownBy(() -> service.execute(command)).isInstanceOf(AccountNotFoundException.class)
                .hasMessageContaining(recipient.toString());
        verify(operations, never()).registerOperation(any());
    }

    @Test
    void mapsCreatedAndReadAccountsAndReportsAbsentAccounts() {
        Account account = account(sender);
        when(accounts.createAccount(owner, Currency.RUB)).thenReturn(account);
        when(accounts.findAccountByUUID(sender)).thenReturn(Optional.of(account));
        when(accounts.findAccountsByOwnerId(owner)).thenReturn(List.of(account));
        var response = service.createAccount(new CreateAccountRequest(owner, Currency.RUB));

        assertThat(response).usingRecursiveComparison().isEqualTo(account);
        assertThat(service.findAccountByUUID(sender)).isEqualTo(response);
        assertThat(service.findAccountsByOwnerId(owner)).containsExactly(response);
        assertThat(service.findAccountsByOwnerId(UUID.randomUUID())).isEmpty();
        assertThatThrownBy(() -> service.findAccountByUUID(recipient)).isInstanceOf(AccountNotFoundException.class);
        assertThatThrownBy(() -> service.findOperationById(operationId)).isInstanceOf(OperationNotFoundException.class);
    }

    @Test
    void preservesStatusUpdateResultsAndReportsAbsentAccounts() {
        when(accounts.updateStatus(sender, AccountStatus.BLOCKED)).thenReturn(AccountUpdateResult.UPDATED,
                AccountUpdateResult.UNCHANGED, AccountUpdateResult.NOT_FOUND);

        assertThat(service.updateStatus(sender, AccountStatus.BLOCKED)).isEqualTo(AccountUpdateResult.UPDATED);
        assertThat(service.updateStatus(sender, AccountStatus.BLOCKED)).isEqualTo(AccountUpdateResult.UNCHANGED);
        assertThatThrownBy(() -> service.updateStatus(sender, AccountStatus.BLOCKED))
                .isInstanceOf(AccountNotFoundException.class);
    }

    @Test
    void rejectsRubToUsdTransferBeforeRegistration() {
        var command = new PaymentCommand(operationId, OperationType.TRANSFER, sender, recipient, BigDecimal.TEN, Currency.RUB);
        when(accounts.findAccountByUUID(sender)).thenReturn(Optional.of(account(sender)));
        when(accounts.findAccountByUUID(recipient)).thenReturn(Optional.of(
                new Account(recipient, UUID.randomUUID(), BigDecimal.ZERO, Currency.USD, AccountStatus.ACTIVE, now, now)));

        assertThatThrownBy(() -> service.execute(command)).isInstanceOf(CurrencyMismatchException.class);
        verify(operations, never()).registerOperation(any());
        verify(strategies.get(OperationType.TRANSFER), never()).execute(any());
    }

    @Test
    void rejectsWrongCurrencyBeforeRegisteringOrCrediting() {
        var command = new PaymentCommand(operationId, OperationType.DEPOSIT, null, recipient, BigDecimal.TEN, Currency.USD);
        when(accounts.findAccountByUUID(recipient)).thenReturn(Optional.of(account(recipient)));

        assertThatThrownBy(() -> service.execute(command)).isInstanceOf(CurrencyMismatchException.class);
        verify(operations, never()).registerOperation(any());
        verify(strategies.get(OperationType.DEPOSIT), never()).execute(any());
    }

    private PaymentCommand command(OperationType type, BigDecimal amount) {
        return new PaymentCommand(operationId, type, type == OperationType.DEPOSIT ? null : sender,
                type == OperationType.WITHDRAW ? null : recipient, amount);
    }

    private PaymentOperation stored(PaymentCommand command, BigDecimal amount) {
        return PaymentOperation.builder().operationId(operationId).operationType(command.type())
                .senderUuid(command.senderUuid()).recipientUuid(command.recipientUuid()).amount(amount)
                .currency(Currency.RUB).createdAt(now).build();
    }

    private Account account(UUID accountId) {
        return new Account(accountId, owner, BigDecimal.TEN, Currency.RUB, AccountStatus.ACTIVE, now, now);
    }
}
