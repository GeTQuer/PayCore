package com.getquer.paycore.payment_service.account.service.strategy;

import com.getquer.paycore.payment_service.PaymentCommand;
import com.getquer.paycore.payment_service.account.exceptions.BalanceUpdateRejectedException;
import com.getquer.paycore.payment_service.account.repository.JdbcAccountRepository;
import com.getquer.paycore.payment_service.operation.enums.OperationType;
import com.getquer.paycore.payment_service.operation.exceptions.InvalidPaymentCommandException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
@RequiredArgsConstructor
public class DepositStrategy implements PaymentStrategy {

    private final JdbcAccountRepository jdbcAccountRepository;

    @Override
    public OperationType getType() {
        return OperationType.DEPOSIT;
    }

    @Override
    public void validate(PaymentCommand command) {
        if (command.senderUuid() != null || command.recipientUuid() == null) {
            throw new InvalidPaymentCommandException("Deposit requires a recipient and no sender");
        }
    }

    @Override
    public void execute(PaymentCommand command) {
        UUID uuid = command.recipientUuid();
        if (!jdbcAccountRepository.deposit(uuid, command.amount())) {
            throw new BalanceUpdateRejectedException(uuid);
        }
    }
}
