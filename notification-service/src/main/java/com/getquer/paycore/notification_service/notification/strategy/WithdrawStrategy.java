package com.getquer.paycore.notification_service.notification.strategy;

import com.getquer.paycore.notification_service.OperationType;
import com.getquer.paycore.notification_service.notification.Notification;
import com.getquer.paycore.notification_service.notification.NotificationRepository;
import com.getquer.paycore.notification_service.notification.NotificationType;
import com.getquer.paycore.notification_service.notification.consumer.PaymentResult;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class WithdrawStrategy implements Strategy {
    private final NotificationRepository repository;

    @Override
    public NotificationType getNotificationType() {
        return NotificationType.WITHDRAW;
    }

    @Override
    public void validate(PaymentResult result) {
        if (result.operationType() != OperationType.WITHDRAW
                || result.senderOwnerId() == null || result.recipientOwnerId() != null) {
            throw new IllegalArgumentException("Некорректные данные для " + getNotificationType());
        }
    }

    @Override
    public Optional<Notification> saveOperation(PaymentResult result) {
        return repository.registerEvent(UUID.randomUUID(), result, result.senderOwnerId(),
                getNotificationType(), message(result));
    }

    private String message(PaymentResult result) {
        return switch (result.status()) {
            case SUCCESS -> "С вашего счёта списано %s %s."
                    .formatted(result.amount(), result.currency());

            case FAILED -> "Не удалось снять %s %s."
                    .formatted(result.amount(), result.currency());
        };
    }
}
