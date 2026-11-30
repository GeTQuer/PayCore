package com.getquer.paycore.payment_service.account.dto;

import com.getquer.paycore.payment_service.account.enums.AccountStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateAccountStatusRequest(@NotNull AccountStatus status) {}
