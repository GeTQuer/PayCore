package com.getquer.paycore.notification_service.notification;

import com.getquer.paycore.notification_service.OperationType;

import java.util.UUID;

public record SavedNotification(
        UUID eventId,
        String notification_type
) {
}
