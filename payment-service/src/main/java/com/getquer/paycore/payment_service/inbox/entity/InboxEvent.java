package com.getquer.paycore.payment_service.inbox.entity;

import com.getquer.paycore.payment_service.inbox.enums.InboxEventStatus;
import lombok.Builder;
import lombok.Value;

import java.time.OffsetDateTime;
import java.util.UUID;

@Value
@Builder
public class InboxEvent {
    UUID eventId;
    UUID operationId;
    String topic;
    String payload;
    InboxEventStatus status;
    int attemptCount;
    OffsetDateTime nextRetryAt;
    OffsetDateTime receivedAt;
    OffsetDateTime processedAt;
    String lastError;
}
