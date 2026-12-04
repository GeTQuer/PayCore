package com.getquer.paycore.transfer_service.dto;

import com.getquer.paycore.transfer_service.enums.OperationType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record PaymentCommandMessage(
        UUID eventId,
        UUID operationId,
        OperationType operationType,
        UUID senderUuid,
        UUID recipientUuid,
        BigDecimal amount,
        Instant createdAt
) {}