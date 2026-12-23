package com.getquer.paycore.contracts;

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
        Currency currency,
        Instant createdAt
) {}
