package com.getquer.paycore.notification_service.notification.strategy;

import com.getquer.paycore.notification_service.notification.NotificationType;
import com.getquer.paycore.notification_service.notification.consumer.PaymentResult;
import org.springframework.stereotype.Component;

@Component
public class WithdrawStrategy implements Strategy {
    @Override
    public NotificationType getNotificationType() {
        return NotificationType.WITHDRAW;
    }

    @Override
    public String message(PaymentResult result) {
        return switch (result.status()) {
            case SUCCESS -> "С вашего счёта списано %s %s."
                    .formatted(result.amount(), result.currency());

            case FAILED -> "Не удалось снять %s %s."
                    .formatted(result.amount(), result.currency());
        };
    }
}
