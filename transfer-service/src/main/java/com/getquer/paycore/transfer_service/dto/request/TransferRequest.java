package com.getquer.paycore.transfer_service.dto.request;

import com.getquer.paycore.transfer_service.enums.OperationType;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;
import java.util.UUID;

public record TransferRequest(

        @NotNull
        UUID operationId,

        @NotNull
        OperationType operationType,

        UUID senderUuid,

        UUID recipientUuid,

        @NotNull
        @Positive
        @Digits(integer = 17, fraction = 2)
        BigDecimal amount

) {}
