package com.getquer.paycore.notification_service.notification.strategy;

import com.getquer.paycore.notification_service.notification.NotificationType;
import com.getquer.paycore.notification_service.notification.consumer.PaymentResult;
import org.springframework.stereotype.Component;

@Component
public class TransferOutStrategy implements Strategy {
    @Override
    public NotificationType getNotificationType() {
        return NotificationType.TRANSFER_OUT;
    }

    @Override
    public String message(PaymentResult result) {
        return switch (result.status()) {
            case SUCCESS -> "Перевод на %s %s выполнен."
                    .formatted(result.amount(), result.currency());

            case FAILED -> "Не удалось выполнить перевод на %s %s."
                    .formatted(result.amount(), result.currency());
        };
    }
}
