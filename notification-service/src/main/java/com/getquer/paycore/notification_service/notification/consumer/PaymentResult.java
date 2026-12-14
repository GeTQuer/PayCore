package com.getquer.paycore.notification_service.notification.consumer;

import com.getquer.paycore.notification_service.OperationType;
import com.getquer.paycore.notification_service.PaymentResultStatus;

import java.math.BigDecimal;
import java.util.Currency;
import java.util.UUID;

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

){}