package com.getquer.paycore.payment_service.account.service.strategy;

import com.getquer.paycore.payment_service.PaymentCommand;
import com.getquer.paycore.payment_service.account.entity.Account;
import com.getquer.paycore.payment_service.account.enums.AccountStatus;
import com.getquer.paycore.payment_service.account.exceptions.AccountNotActiveException;
import com.getquer.paycore.payment_service.account.exceptions.AccountNotFoundException;
import com.getquer.paycore.payment_service.account.exceptions.CurrencyMismatchException;
import com.getquer.paycore.payment_service.account.exceptions.InsufficientFundsException;
import com.getquer.paycore.payment_service.account.exceptions.SelfTransferException;
import com.getquer.paycore.payment_service.account.exceptions.TransferFailedException;
import com.getquer.paycore.payment_service.account.repository.JdbcAccountRepository;
import com.getquer.paycore.payment_service.operation.enums.OperationType;
import com.getquer.paycore.payment_service.operation.exceptions.InvalidPaymentCommandException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class TransferStrategy implements PaymentStrategy {

    private final JdbcAccountRepository jdbcAccountRepository;

    @Override
    public OperationType getType() {
        return OperationType.TRANSFER;
    }

    @Override
    public void validate(PaymentCommand command) {
        if (command.senderUuid() == null || command.recipientUuid() == null) {
            throw new InvalidPaymentCommandException("Transfer requires a sender and a recipient");
        }
        if (command.senderUuid().equals(command.recipientUuid())) {
            throw new SelfTransferException();
        }
    }

    @Override
    public void execute(PaymentCommand command) {
        List<Account> accounts = jdbcAccountRepository.findAccountsForUpdate(command.senderUuid(), command.recipientUuid());
        Account sender = findAccount(accounts, command.senderUuid());
        Account recipient = findAccount(accounts, command.recipientUuid());

        requireActive(sender);
        requireActive(recipient);
        if (sender.getCurrency() != recipient.getCurrency()) {
            throw new CurrencyMismatchException();
        }
        if (sender.getBalance().compareTo(command.amount()) < 0) {
            throw new InsufficientFundsException(sender.getUuid());
        }
        if (!jdbcAccountRepository.withdraw(sender.getUuid(), command.amount())
                || !jdbcAccountRepository.deposit(recipient.getUuid(), command.amount())) {
            throw new TransferFailedException();
        }
    }

    private Account findAccount(List<Account> accounts, UUID uuid) {
        return accounts.stream()
                .filter(account -> account.getUuid().equals(uuid))
                .findFirst()
                .orElseThrow(() -> new AccountNotFoundException(uuid));
    }

    private void requireActive(Account account) {
        if (account.getStatus() != AccountStatus.ACTIVE) {
            throw new AccountNotActiveException(account.getUuid());
        }
    }
}
