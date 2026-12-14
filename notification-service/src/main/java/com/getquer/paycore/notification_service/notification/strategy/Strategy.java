package com.getquer.paycore.notification_service.notification.strategy;

import com.getquer.paycore.notification_service.notification.NotificationType;
import com.getquer.paycore.notification_service.notification.consumer.PaymentResult;

public interface Strategy {

    NotificationType getNotificationType();

    String message(PaymentResult result);
}
