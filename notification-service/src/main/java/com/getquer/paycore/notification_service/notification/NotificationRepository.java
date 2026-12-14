package com.getquer.paycore.notification_service.notification;


import com.getquer.paycore.notification_service.notification.consumer.PaymentResult;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface NotificationRepository {
    Optional<Notification> findById(UUID notificationId);

    Optional<Notification> registerEvent(UUID id, PaymentResult result, UUID ownerId,
                                         NotificationType type, String message);

    List<Notification> findByOwner(UUID ownerId, int limit, long offset);

    boolean markRead(UUID ownerId, UUID id);
}
