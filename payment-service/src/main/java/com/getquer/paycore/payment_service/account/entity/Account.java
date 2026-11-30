package com.getquer.paycore.payment_service.account.entity;

import com.getquer.paycore.payment_service.account.enums.AccountStatus;
import com.getquer.paycore.payment_service.common.enums.Currency;
import lombok.Value;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Value
public class Account {
    UUID uuid;
    UUID ownerId;
    BigDecimal balance;
    Currency currency;
    AccountStatus status;
    OffsetDateTime createdAt;
    OffsetDateTime updatedAt;
}
