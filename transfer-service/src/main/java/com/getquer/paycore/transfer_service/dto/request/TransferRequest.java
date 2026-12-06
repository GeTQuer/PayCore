package com.getquer.paycore.transfer_service.dto.request;

import com.getquer.paycore.transfer_service.enums.OperationType;
import jakarta.validation.constraints.Digits;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;
import java.util.UUID;

public record TransferRequest(

        @NotNull
        @Schema(description = "UUID операции. Создайте новый для новой команды и сохраните для повторов.", example = "33333333-3333-4333-8333-333333333303")
        UUID operationId,

        @Schema(description = "Тип команды для перевода между счетами.", example = "TRANSFER")
        @NotNull
        OperationType operationType,

        @Schema(description = "UUID счёта списания. Возьмите uuid из ответа Payment Service.", example = "11111111-1111-4111-8111-111111111111")
        UUID senderUuid,

        @Schema(description = "UUID счёта зачисления. Возьмите uuid из ответа Payment Service.", example = "22222222-2222-4222-8222-222222222222")
        UUID recipientUuid,

        @NotNull
        @Positive
        @Digits(integer = 17, fraction = 2)
        @Schema(description = "Положительная сумма с точностью до двух знаков после запятой.", example = "25.00")
        BigDecimal amount

) {}
