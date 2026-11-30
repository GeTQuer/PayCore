package com.getquer.paycore.payment_service;

import com.getquer.paycore.payment_service.operation.enums.OperationType;

import java.math.BigDecimal;
import java.util.UUID;

public record PaymentCommand(
        UUID operationId,
        OperationType type,
        UUID senderUuid,
        UUID recipientUuid,
        BigDecimal amount
) {}
