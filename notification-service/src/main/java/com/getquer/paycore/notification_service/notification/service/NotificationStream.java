package com.getquer.paycore.notification_service.notification.service;

import com.getquer.paycore.notification_service.notification.Notification;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class NotificationStream {
    private final ConcurrentHashMap<UUID, Set<SseEmitter>> subscriptions = new ConcurrentHashMap<>();

    public SseEmitter subscribe(UUID ownerId) throws IOException {
        var emitter = new SseEmitter(300_000L);
        emitter.send(SseEmitter.event().comment("connected"));
        emitter.onCompletion(() -> remove(ownerId, emitter));
        emitter.onTimeout(emitter::complete);
        emitter.onError(error -> remove(ownerId, emitter));
        subscriptions.compute(ownerId, (id, current) -> {
            Set<SseEmitter> clients = current == null ? ConcurrentHashMap.newKeySet() : current;
            clients.add(emitter);
            return clients;
        });
        return emitter;
    }

    @Async
    @TransactionalEventListener
    public void send(Notification notification) {
        for (SseEmitter emitter : subscriptions.getOrDefault(notification.ownerId(), Set.of())) {
            try {
                emitter.send(SseEmitter.event().id(notification.id().toString()).data(notification));
            } catch (IOException | IllegalStateException error) {
                remove(notification.ownerId(), emitter);
            }
        }
    }

    private void remove(UUID ownerId, SseEmitter emitter) {
        subscriptions.computeIfPresent(ownerId, (id, clients) -> {
            clients.remove(emitter);
            return clients.isEmpty() ? null : clients;
        });
    }
}
