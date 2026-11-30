package com.getquer.paycore.payment_service.operation.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;
import java.util.UUID;

public record WithdrawRequest(
        @NotNull UUID operationId,
        @NotNull UUID senderUuid,
        @NotNull @Positive BigDecimal amount
) {}
