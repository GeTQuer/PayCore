package com.getquer.paycore.transfer_service.dto.request;

import com.getquer.paycore.transfer_service.enums.Currency;
import jakarta.validation.constraints.Digits;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;
import java.util.UUID;

public record WithdrawRequest(

        @NotNull
        @Schema(description = "UUID счёта списания. Возьмите uuid из ответа Payment Service.", example = "11111111-1111-4111-8111-111111111111")
        UUID senderUuid,

        @NotNull
        @Positive
        @Digits(integer = 17, fraction = 2)
        @Schema(description = "Положительная сумма с точностью до двух знаков после запятой.", example = "10.00")
        BigDecimal amount,

        @NotNull
        @Schema(description = "Валюта операции", example = "RUB")
        Currency currency

) {}
