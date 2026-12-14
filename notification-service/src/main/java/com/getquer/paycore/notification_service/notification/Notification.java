package com.getquer.paycore.notification_service.notification;

import java.time.OffsetDateTime;
import java.util.UUID;

public record Notification(
        UUID id,
        UUID eventId,
        UUID operationId,
        UUID ownerId,
        String notificationType,
        String message,
        boolean isRead,
        OffsetDateTime createdAt
) {}
