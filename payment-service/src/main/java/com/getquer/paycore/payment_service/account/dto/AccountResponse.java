package com.getquer.paycore.payment_service.account.dto;

import com.getquer.paycore.payment_service.account.enums.AccountStatus;
import com.getquer.paycore.payment_service.common.enums.Currency;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record AccountResponse(
        UUID uuid,
        UUID ownerId,
        BigDecimal balance,
        Currency currency,
        AccountStatus status,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {}
