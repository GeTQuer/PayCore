package com.getquer.paycore.notification_service.notification.strategy;

import com.getquer.paycore.notification_service.notification.NotificationType;
import com.getquer.paycore.notification_service.notification.consumer.PaymentResult;
import org.springframework.stereotype.Component;

@Component
public class TransferInStrategy implements Strategy {
    @Override
    public NotificationType getNotificationType() {
        return NotificationType.TRANSFER_IN;
    }

    @Override
    public String message(PaymentResult result) {
        if (!result.recipientOwnerId().equals(result.senderOwnerId())) {
            return switch (result.status()) {
                case SUCCESS -> "Вам перевели %s %s.".formatted(result.amount(), result.currency());
                case FAILED -> "Входящий перевод на %s %s не выполнен.".formatted(result.amount(), result.currency());
            };
        }
        return switch (result.status()) {
            case SUCCESS -> "Перевод между вашими счетами на %s %s выполнен."
                    .formatted(result.amount(), result.currency());

            case FAILED -> "Не удалось выполнить перевод между вашими счетами на %s %s."
                    .formatted(result.amount(), result.currency());
        };
    }
}
