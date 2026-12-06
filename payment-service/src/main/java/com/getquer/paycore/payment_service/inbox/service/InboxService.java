package com.getquer.paycore.payment_service.inbox.service;


import com.getquer.paycore.payment_service.inbox.PaymentCommandMessage;
import com.getquer.paycore.payment_service.inbox.entity.InboxEvent;
import com.getquer.paycore.payment_service.inbox.enums.InboxEventStatus;
import com.getquer.paycore.payment_service.inbox.repository.InboxEventRepository;
import com.getquer.paycore.payment_service.operation.exceptions.IdempotencyConflictException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;

@Service
@Slf4j
@RequiredArgsConstructor
public class InboxService {
    private final InboxEventRepository inboxEventRepository;
    private final ObjectMapper objectMapper;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional
    public void register(String topic, String payload) {

        PaymentCommandMessage message;

        try {
            message = objectMapper.readValue(
                    payload,
                    PaymentCommandMessage.class
            );
        } catch (JacksonException e) {
            throw new IllegalArgumentException("Неверный payload", e);
        }

        InboxEvent event = InboxEvent.builder()
                .eventId(message.eventId())
                .operationId(message.operationId())
                .topic(topic)
                .payload(payload)
                .status(InboxEventStatus.PENDING)
                .build();

        int inserted = inboxEventRepository.saveIfAbsent(event);

        if (inserted == 0) {
            validateIdempotency(event.getEventId(), payload);
            return;
        }

        log.info("Входящее событие сохранено: {}", event.getEventId());

        eventPublisher.publishEvent(message);
    }

    private void validateIdempotency(UUID eventId, String payload) {

        if (!inboxEventRepository.isPayloadIdentical(eventId, payload)) {
            throw new IdempotencyConflictException(eventId);
        }

        log.debug("Дубль при вставке в БД: {}", eventId);
    }



}


