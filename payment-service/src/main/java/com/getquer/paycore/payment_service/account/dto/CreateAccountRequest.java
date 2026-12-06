package com.getquer.paycore.payment_service.account.dto;

import com.getquer.paycore.payment_service.common.enums.Currency;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record CreateAccountRequest(
        @Schema(description = "UUID владельца. Одному владельцу могут принадлежать несколько счетов.", example = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa")
        @NotNull UUID ownerId,
        @Schema(description = "Валюта счёта.", example = "RUB")
        @NotNull Currency currency
) {}
