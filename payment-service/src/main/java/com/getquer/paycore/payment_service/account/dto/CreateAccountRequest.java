package com.getquer.paycore.payment_service.account.dto;

import com.getquer.paycore.payment_service.common.enums.Currency;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record CreateAccountRequest(@NotNull UUID ownerId, @NotNull Currency currency) {}
