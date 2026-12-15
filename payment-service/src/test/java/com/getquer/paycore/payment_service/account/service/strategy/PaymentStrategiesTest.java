package com.getquer.paycore.payment_service.account.service.strategy;

import com.getquer.paycore.payment_service.PaymentCommand;
import com.getquer.paycore.payment_service.account.entity.Account;
import com.getquer.paycore.payment_service.account.enums.AccountStatus;
import com.getquer.paycore.payment_service.account.exceptions.AccountNotActiveException;
import com.getquer.paycore.payment_service.account.exceptions.AccountNotFoundException;
import com.getquer.paycore.payment_service.account.exceptions.BalanceLimitExceededException;
import com.getquer.paycore.payment_service.account.exceptions.CurrencyMismatchException;
import com.getquer.paycore.payment_service.account.exceptions.InsufficientFundsException;
import com.getquer.paycore.payment_service.account.exceptions.SelfTransferException;
import com.getquer.paycore.payment_service.account.enums.BalanceUpdateResult;
import com.getquer.paycore.payment_service.account.repository.JdbcAccountRepository;
import com.getquer.paycore.payment_service.common.enums.Currency;
import com.getquer.paycore.payment_service.operation.enums.OperationType;
import com.getquer.paycore.payment_service.operation.exceptions.InvalidPaymentCommandException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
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

class PaymentStrategiesTest {

    private final JdbcAccountRepository accounts = mock(JdbcAccountRepository.class);
    private final TransferStrategy transfer = new TransferStrategy(accounts);
    private final UUID sender = UUID.randomUUID();
    private final UUID recipient = UUID.randomUUID();
    private final UUID operationId = UUID.randomUUID();
    private final BigDecimal amount = BigDecimal.TEN;
    private final PaymentCommand transferCommand = command(OperationType.TRANSFER, sender, recipient);

    @Test
    void depositRequiresOnlyARecipientAndRejectsUnchangedBalance() {
        DepositStrategy deposit = new DepositStrategy(accounts);
        PaymentCommand command = command(OperationType.DEPOSIT, null, recipient);

        assertThat(deposit.getType()).isEqualTo(OperationType.DEPOSIT);
        deposit.validate(command);
        assertThatThrownBy(() -> deposit.validate(command(OperationType.DEPOSIT, sender, recipient)))
                .isInstanceOf(InvalidPaymentCommandException.class);
        assertThatThrownBy(() -> deposit.validate(command(OperationType.DEPOSIT, null, null)))
                .isInstanceOf(InvalidPaymentCommandException.class);
        verifyNoInteractions(accounts);
        when(accounts.deposit(recipient, amount)).thenReturn(BalanceUpdateResult.UPDATED, BalanceUpdateResult.BALANCE_LIMIT_EXCEEDED);
        deposit.execute(command);
        assertThatThrownBy(() -> deposit.execute(command)).isInstanceOf(BalanceLimitExceededException.class);
    }

    @Test
    void withdrawRequiresOnlyASenderAndRejectsUnchangedBalance() {
        WithdrawStrategy withdraw = new WithdrawStrategy(accounts);
        PaymentCommand command = command(OperationType.WITHDRAW, sender, null);

        assertThat(withdraw.getType()).isEqualTo(OperationType.WITHDRAW);
        withdraw.validate(command);
        assertThatThrownBy(() -> withdraw.validate(command(OperationType.WITHDRAW, sender, recipient)))
                .isInstanceOf(InvalidPaymentCommandException.class);
        assertThatThrownBy(() -> withdraw.validate(command(OperationType.WITHDRAW, null, null)))
                .isInstanceOf(InvalidPaymentCommandException.class);
        verifyNoInteractions(accounts);
        when(accounts.withdraw(sender, amount)).thenReturn(BalanceUpdateResult.UPDATED, BalanceUpdateResult.INSUFFICIENT_FUNDS);
        withdraw.execute(command);
        assertThatThrownBy(() -> withdraw.execute(command)).isInstanceOf(InsufficientFundsException.class);
    }

    @Test
    void transferValidatesOnlyCommandStructure() {
        assertThat(transfer.getType()).isEqualTo(OperationType.TRANSFER);
        transfer.validate(transferCommand);
        assertThatThrownBy(() -> transfer.validate(command(OperationType.TRANSFER, sender, null)))
                .isInstanceOf(InvalidPaymentCommandException.class);
        assertThatThrownBy(() -> transfer.validate(command(OperationType.TRANSFER, sender, sender)))
                .isInstanceOf(SelfTransferException.class);
        verifyNoInteractions(accounts);
    }

    @Test
    void transfersByUuidWithRecipientFirstInLockOrder() {
        when(accounts.findAccountsForUpdate(sender, recipient)).thenReturn(List.of(active(recipient), active(sender)));
        when(accounts.withdraw(sender, amount)).thenReturn(BalanceUpdateResult.UPDATED);
        when(accounts.deposit(recipient, amount)).thenReturn(BalanceUpdateResult.UPDATED);

        transfer.execute(transferCommand);

        var order = inOrder(accounts);
        order.verify(accounts).findAccountsForUpdate(sender, recipient);
        order.verify(accounts).withdraw(sender, amount);
        order.verify(accounts).deposit(recipient, amount);
    }

    @Test
    void validatesLockedAccountsBeforeMutatingBalances() {
        when(accounts.findAccountsForUpdate(sender, recipient))
                .thenReturn(List.of(active(sender)))
                .thenReturn(List.of(active(sender), account(recipient, BigDecimal.ZERO, Currency.RUB, AccountStatus.BLOCKED)))
                .thenReturn(List.of(active(sender), account(recipient, BigDecimal.ZERO, Currency.USD, AccountStatus.ACTIVE)))
                .thenReturn(List.of(account(sender, BigDecimal.ONE, Currency.RUB, AccountStatus.ACTIVE), active(recipient)));

        assertThatThrownBy(() -> transfer.execute(transferCommand)).isInstanceOf(AccountNotFoundException.class);
        assertThatThrownBy(() -> transfer.execute(transferCommand)).isInstanceOf(AccountNotActiveException.class);
        assertThatThrownBy(() -> transfer.execute(transferCommand)).isInstanceOf(CurrencyMismatchException.class);
        assertThatThrownBy(() -> transfer.execute(transferCommand)).isInstanceOf(InsufficientFundsException.class);
        verify(accounts, never()).withdraw(any(), any());
        verify(accounts, never()).deposit(any(), any());
    }

    @Test
    void rejectsTransferIfEitherUpdateFails() {
        when(accounts.findAccountsForUpdate(sender, recipient)).thenReturn(List.of(active(sender), active(recipient)));
        when(accounts.withdraw(sender, amount)).thenReturn(BalanceUpdateResult.NOT_ACTIVE, BalanceUpdateResult.UPDATED);
        when(accounts.deposit(recipient, amount)).thenReturn(BalanceUpdateResult.NOT_FOUND);

        assertThatThrownBy(() -> transfer.execute(transferCommand)).isInstanceOf(AccountNotActiveException.class);
        verify(accounts, never()).deposit(any(), any());
        assertThatThrownBy(() -> transfer.execute(transferCommand)).isInstanceOf(AccountNotFoundException.class);
        verify(accounts).deposit(recipient, amount);
    }

    private PaymentCommand command(OperationType type, UUID from, UUID to) {
        return new PaymentCommand(operationId, type, from, to, amount);
    }

    private Account active(UUID uuid) {
        return account(uuid, amount, Currency.RUB, AccountStatus.ACTIVE);
    }

    private Account account(UUID uuid, BigDecimal balance, Currency currency, AccountStatus status) {
        OffsetDateTime now = OffsetDateTime.now();
        return new Account(uuid, UUID.randomUUID(), balance, currency, status, now, now);
    }
}
