package com.getquer.paycore.payment_service.account.dto;

import com.getquer.paycore.payment_service.account.enums.AccountStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

public record UpdateAccountStatusRequest(
        @Schema(description = "Целевой статус счёта.", example = "BLOCKED")
        @NotNull AccountStatus status
) {}
