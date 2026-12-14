package com.getquer.paycore.notification_service.notification.service;

import com.getquer.paycore.notification_service.notification.Notification;
import com.getquer.paycore.notification_service.notification.consumer.PaymentResult;
import com.getquer.paycore.notification_service.notification.NotificationRepository;
import com.getquer.paycore.notification_service.notification.NotificationType;
import com.getquer.paycore.notification_service.notification.strategy.Strategy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@Slf4j
public class NotificationService {
    private final NotificationRepository repository;
    private final ApplicationEventPublisher publisher;
    private final Map<NotificationType, Strategy> strategies;

    public NotificationService(
            NotificationRepository repository,
            ApplicationEventPublisher publisher,
            List<Strategy> strategies) {
        this.repository = repository;
        this.publisher = publisher;
        this.strategies = new EnumMap<>(NotificationType.class);
        for (Strategy strategy : strategies) {
            NotificationType type = strategy.getNotificationType();
            if (type == null) {
                throw new IllegalStateException("Notification strategy must declare a notification type");
            }
            if (this.strategies.putIfAbsent(type, strategy) != null) {
                throw new IllegalStateException("Duplicate notification strategy for " + type);
            }
        }
        for (NotificationType type : NotificationType.values()) {
            if (!this.strategies.containsKey(type)) {
                throw new IllegalStateException("Missing notification strategy for " + type);
            }
        }
    }

    @Transactional
    public void execute(PaymentResult result) {
        if (result.eventId() == null || result.operationId() == null || result.status() == null) {
            throw new IllegalArgumentException("Отсутствуют идентификаторы или статус платежа");
        }
        UUID sender = result.senderOwnerId();
        UUID recipient = result.recipientOwnerId();
        if (sender == null && recipient == null) {
            log.warn("Нет владельцев для уведомления: eventId={}", result.eventId());
            return;
        }
        if (result.operationType() == null || result.amount() == null || result.currency() == null) {
            throw new IllegalArgumentException("Неполные реквизиты платежа: " + result.eventId());
        }
        switch (result.operationType()) {
            case DEPOSIT -> save(result, recipient, NotificationType.DEPOSIT);
            case WITHDRAW -> save(result, sender, NotificationType.WITHDRAW);
            case TRANSFER -> {
                if (sender != null && !sender.equals(recipient)) {
                    save(result, sender, NotificationType.TRANSFER_OUT);
                }
                if (recipient != null) {
                    save(result, recipient, NotificationType.TRANSFER_IN);
                }
            }
        }
    }

    private void save(PaymentResult result, UUID ownerId, NotificationType type) {
        if (ownerId == null) {
            throw new IllegalArgumentException("Нет владельца для " + type);
        }
        String message = strategies.get(type).message(result);
        repository.registerEvent(UUID.randomUUID(), result, ownerId, type, message)
                .ifPresent(publisher::publishEvent);
    }

    public List<Notification> history(UUID ownerId, int page, int size) {
        return repository.findByOwner(ownerId, size, (long) page * size);
    }

    public boolean markRead(UUID ownerId, UUID id) {
        return repository.markRead(ownerId, id);
    }
}
