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
public class WithdrawStrategy implements PaymentStrategy {

    private final JdbcAccountRepository jdbcAccountRepository;

    @Override
    public OperationType getType() {
        return OperationType.WITHDRAW;
    }

    @Override
    public void validate(PaymentCommand command) {
        if (command.senderUuid() == null || command.recipientUuid() != null) {
            throw new InvalidPaymentCommandException("Withdrawal requires a sender and no recipient");
        }
    }

    @Override
    public void execute(PaymentCommand command) {
        UUID uuid = command.senderUuid();
        if (!jdbcAccountRepository.withdraw(uuid, command.amount())) {
            throw new BalanceUpdateRejectedException(uuid);
        }
    }
}
