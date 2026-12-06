package com.getquer.paycore.payment_service.outbox.repository;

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
    @Nullable String lastError;
    @Nullable OffsetDateTime publishedAt;
}
