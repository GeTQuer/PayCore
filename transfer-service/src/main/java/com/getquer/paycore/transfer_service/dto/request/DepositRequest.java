package com.getquer.paycore.transfer_service.dto.request;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;
import java.util.UUID;

public record DepositRequest(

        @NotNull
        UUID operationId,

        @NotNull
        UUID recipientUuid,

        @NotNull
        @Positive
        @Digits(integer = 17, fraction = 2)
        BigDecimal amount

) {}