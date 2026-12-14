package com.getquer.paycore.payment_service.outbox.repository;

import com.getquer.paycore.payment_service.common.enums.Currency;
import com.getquer.paycore.payment_service.operation.enums.OperationType;
import com.getquer.paycore.payment_service.outbox.OutboxPublishStatus;
import com.getquer.paycore.payment_service.outbox.PaymentResultStatus;
import lombok.Builder;
import lombok.Value;
import org.jspecify.annotations.Nullable;

import java.time.OffsetDateTime;
import java.math.BigDecimal;
import java.util.UUID;

@Value
@Builder
public class OutboxEntity {
    UUID eventId;
    UUID operationId;
    PaymentResultStatus status;
    OperationType operationType;
    @Nullable UUID senderOwnerId;
    @Nullable UUID recipientOwnerId;
    BigDecimal amount;
    @Nullable Currency currency;
    @Nullable String errorCode;
    OutboxPublishStatus publishStatus;
    @Nullable String lastError;
    @Nullable OffsetDateTime publishedAt;
    @Nullable OffsetDateTime lockedUntil;
}
