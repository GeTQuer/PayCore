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
public class TransferInStrategy implements Strategy {
    private final NotificationRepository repository;

    @Override
    public NotificationType getNotificationType() {
        return NotificationType.TRANSFER_IN;
    }

    @Override
    public void validate(PaymentResult result) {
        if (result.operationType() != OperationType.TRANSFER
                || result.recipientOwnerId() == null) {
            throw new IllegalArgumentException("Некорректные данные для " + getNotificationType());
        }
    }

    @Override
    public Optional<Notification> saveOperation(PaymentResult result) {
        return repository.registerEvent(UUID.randomUUID(), result, result.recipientOwnerId(),
                getNotificationType(), message(result));
    }

    private String message(PaymentResult result) {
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
