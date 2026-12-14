package com.getquer.paycore.payment_service;

import com.getquer.paycore.payment_service.common.enums.Currency;
import com.getquer.paycore.payment_service.operation.enums.OperationType;

import java.math.BigDecimal;
import java.util.UUID;

public record PaymentCommand(
        UUID operationId,
        OperationType type,
        UUID senderUuid,
        UUID recipientUuid,
        BigDecimal amount,
        Currency currency
) {
    public PaymentCommand(UUID operationId, OperationType type, UUID senderUuid, UUID recipientUuid, BigDecimal amount) {
        this(operationId, type, senderUuid, recipientUuid, amount, null);
    }
}
