package com.getquer.paycore.payment_service.operation.dto;

import com.getquer.paycore.payment_service.common.enums.Currency;
import com.getquer.paycore.payment_service.operation.entity.PaymentOperation;
import com.getquer.paycore.payment_service.operation.enums.OperationType;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record PaymentOperationResponse(
        UUID operationId,
        UUID senderUuid,
        UUID recipientUuid,
        OperationType operationType,
        BigDecimal amount,
        Currency currency,
        OffsetDateTime createdAt
) {

    public static PaymentOperationResponse from(PaymentOperation operation) {
        return new PaymentOperationResponse(operation.getOperationId(), operation.getSenderUuid(),
                operation.getRecipientUuid(), operation.getOperationType(), operation.getAmount(),
                operation.getCurrency(), operation.getCreatedAt());
    }
}
