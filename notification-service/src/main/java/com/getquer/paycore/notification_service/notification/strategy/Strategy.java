package com.getquer.paycore.notification_service.notification.strategy;

import com.getquer.paycore.notification_service.notification.Notification;
import com.getquer.paycore.notification_service.notification.NotificationType;
import com.getquer.paycore.notification_service.notification.consumer.PaymentResult;

import java.util.Optional;

public interface Strategy {

    NotificationType getNotificationType();

    void validate(PaymentResult result);

    Optional<Notification> saveOperation(PaymentResult result);
}
