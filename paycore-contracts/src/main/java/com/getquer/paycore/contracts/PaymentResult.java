package com.getquer.paycore.contracts;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record PaymentResult(
        UUID eventId,
        UUID operationId,
        PaymentResultStatus status,
        String lastError,
        OperationType operationType,
        UUID senderOwnerId,
        UUID recipientOwnerId,
        BigDecimal amount,
        Currency currency,
        String errorCode
) {}
