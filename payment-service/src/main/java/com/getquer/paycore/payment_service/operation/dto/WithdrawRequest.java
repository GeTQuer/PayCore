package com.getquer.paycore.payment_service.operation.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;
import java.util.UUID;

public record WithdrawRequest(
        @Schema(description = "UUID операции. Создайте новый для новой команды и сохраните для повторов.", example = "33333333-3333-4333-8333-333333333302")
        @NotNull UUID operationId,
        @Schema(description = "UUID счёта списания. Возьмите uuid из ответа Payment Service.", example = "11111111-1111-4111-8111-111111111111")
        @NotNull UUID senderUuid,
        @Schema(description = "Положительная сумма с точностью до двух знаков после запятой.", example = "10.00")
        @NotNull @Positive BigDecimal amount
) {}
