package com.getquer.paycore.payment_service.outbox.repository;

import com.getquer.paycore.payment_service.outbox.OutboxPublishStatus;
import com.getquer.paycore.payment_service.outbox.PaymentResultStatus;
import lombok.Builder;
import lombok.Value;
import org.jspecify.annotations.Nullable;

import java.time.OffsetDateTime;
import java.util.UUID;

@Value
@Builder
public class OutboxEntity {
    UUID eventId;
    UUID operationId;
    PaymentResultStatus status;
    OutboxPublishStatus publishStatus;
    @Nullable String lastError;
    @Nullable OffsetDateTime publishedAt;
    @Nullable OffsetDateTime lockedUntil;
}
