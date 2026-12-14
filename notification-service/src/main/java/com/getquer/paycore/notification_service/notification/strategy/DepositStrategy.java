package com.getquer.paycore.notification_service.notification.strategy;

import com.getquer.paycore.notification_service.notification.NotificationType;
import com.getquer.paycore.notification_service.notification.consumer.PaymentResult;
import org.springframework.stereotype.Component;

@Component
public class DepositStrategy implements Strategy {
    @Override
    public NotificationType getNotificationType() {
        return NotificationType.DEPOSIT;
    }

    @Override
    public String message(PaymentResult result) {
        return switch (result.status()) {
            case SUCCESS -> "Ваш счёт пополнен на %s %s."
                    .formatted(result.amount(), result.currency());

            case FAILED -> "Не удалось пополнить счёт на %s %s."
                    .formatted(result.amount(), result.currency());
        };
    }
}
