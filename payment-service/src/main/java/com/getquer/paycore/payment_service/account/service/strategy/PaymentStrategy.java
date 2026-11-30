package com.getquer.paycore.payment_service.account.service.strategy;

import com.getquer.paycore.payment_service.PaymentCommand;
import com.getquer.paycore.payment_service.operation.enums.OperationType;

public interface PaymentStrategy {

    OperationType getType();

    void validate(PaymentCommand command);

    void execute(PaymentCommand command);
}
