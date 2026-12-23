package com.getquer.paycore.transfer_service.dto.request;

import com.getquer.paycore.contracts.Currency;
import com.getquer.paycore.contracts.OperationType;

import java.math.BigDecimal;
import java.util.UUID;

public record TransferCommand(
        UUID operationId,
        OperationType operationType,
        UUID senderUuid,
        UUID recipientUuid,
        BigDecimal amount,
        Currency currency
) {}
