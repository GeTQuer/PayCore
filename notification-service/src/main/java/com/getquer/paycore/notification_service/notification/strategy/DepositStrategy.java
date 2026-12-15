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
public class DepositStrategy implements Strategy {
    private final NotificationRepository repository;

    @Override
    public NotificationType getNotificationType() {
        return NotificationType.DEPOSIT;
    }

    @Override
    public void validate(PaymentResult result) {
        if (result.operationType() != OperationType.DEPOSIT
                || result.recipientOwnerId() == null || result.senderOwnerId() != null) {
            throw new IllegalArgumentException("Некорректные данные для " + getNotificationType());
        }
    }

    @Override
    public Optional<Notification> saveOperation(PaymentResult result) {
        return repository.registerEvent(UUID.randomUUID(), result, result.recipientOwnerId(),
                getNotificationType(), message(result));
    }

    private String message(PaymentResult result) {
        return switch (result.status()) {
            case SUCCESS -> "Ваш счёт пополнен на %s %s."
                    .formatted(result.amount(), result.currency());

            case FAILED -> "Не удалось пополнить счёт на %s %s."
                    .formatted(result.amount(), result.currency());
        };
    }
}
