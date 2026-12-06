package com.getquer.paycore.payment_service.operation.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;
import java.util.UUID;

public record DepositRequest(
        @Schema(description = "UUID операции. Создайте новый для новой команды и сохраните для повторов.", example = "33333333-3333-4333-8333-333333333301")
        @NotNull UUID operationId,
        @Schema(description = "UUID счёта зачисления. Возьмите uuid из ответа Payment Service.", example = "22222222-2222-4222-8222-222222222222")
        @NotNull UUID recipientUuid,
        @Schema(description = "Положительная сумма с точностью до двух знаков после запятой.", example = "100.00")
        @NotNull @Positive BigDecimal amount
) {}
