package com.getquer.paycore.payment_service.operation.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;
import java.util.UUID;

public record TransferRequest(
        @NotNull UUID operationId,
        @NotNull UUID senderUuid,
        @NotNull UUID recipientUuid,
        @NotNull @Positive BigDecimal amount
) {}
