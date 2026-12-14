package com.getquer.paycore.transfer_service.outbox;

import com.getquer.paycore.transfer_service.dto.PaymentCommandMessage;
import com.getquer.paycore.transfer_service.dto.request.TransferCommand;
import com.getquer.paycore.transfer_service.entity.OutboxEvent;
import com.getquer.paycore.transfer_service.exception.OutboxRegistrationException;
import com.getquer.paycore.transfer_service.outbox.events.OutboxPublishedEvent;
import com.getquer.paycore.transfer_service.repository.OutboxEventRepository;
import com.getquer.paycore.transfer_service.status.OutboxEventStatus;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.UUID;

@Service
@Slf4j
@RequiredArgsConstructor
public class OutboxService {
    private static final String TOPIC = "payment-commands";

    private final OutboxEventRepository outboxRepository;
    private final ObjectMapper objectMapper;
    private final ApplicationEventPublisher publisher;

    @Transactional(propagation = Propagation.MANDATORY)
    public void register(TransferCommand command) {
        PaymentCommandMessage message = new PaymentCommandMessage(
                UUID.randomUUID(),
                command.operationId(),
                command.operationType(),
                command.senderUuid(),
                command.recipientUuid(),
                command.amount(),
                command.currency(),
                Instant.now()
        );

        String payload;
        try {
            payload = objectMapper.writeValueAsString(message);
        } catch (Exception e) {
            throw new OutboxRegistrationException("Не удалось сериализовать событие для operationId=" + command.operationId(), e);
        }

        log.info("Регистрация исходящего события eventId={}, operationId={}", message.eventId(), message.operationId());
        int inserted = outboxRepository.registerEvent(message, TOPIC, payload);
        if (inserted == 0) {
            log.warn("Не удалось зарегистрировать исходящее событие (уже существует): operationId={}", command.operationId());
            throw new OutboxRegistrationException("Исходящее событие уже зарегистрировано для operationId=" + command.operationId());
        }
    }
    @Transactional
    public void markPublished(OutboxEvent event) {
        var claim = outboxRepository.findClaimForUpdate(event.getEventId(), event.getNextRetryAt());
        if (claim.isEmpty()) {
            return;
        }
        var toUpdate = claim.get();
        toUpdate.setStatus(OutboxEventStatus.PUBLISHED);
        toUpdate.setPublishedAt(Instant.now());
        toUpdate.setNextRetryAt(null);
        toUpdate.setLastError(null);

        publisher.publishEvent(new OutboxPublishedEvent(
                toUpdate.getEventId(),
                toUpdate.getOperationId(),
                toUpdate.getTopic()
        ));

    }
    @Transactional
    public void markPending(OutboxEvent event, String error) {
        var claim = outboxRepository.findClaimForUpdate(event.getEventId(), event.getNextRetryAt());
        if (claim.isEmpty()) {
            return;
        }
        var toUpdate = claim.get();
        toUpdate.setStatus(OutboxEventStatus.PENDING);
        toUpdate.setLastError(error);
        toUpdate.setNextRetryAt(Instant.now().plusSeconds(5));
    }
}
