package com.getquer.paycore.transfer_service.dto.response;

import com.getquer.paycore.transfer_service.enums.Currency;
import com.getquer.paycore.transfer_service.enums.OperationType;
import com.getquer.paycore.transfer_service.status.TransferStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record TransferResponse(
        UUID operationId,
        OperationType operationType,
        UUID senderUuid,
        UUID recipientUuid,
        BigDecimal amount,
        Currency currency,
        TransferStatus status,
        String errorMessage,
        Instant createdAt,
        Instant updatedAt
) {}
