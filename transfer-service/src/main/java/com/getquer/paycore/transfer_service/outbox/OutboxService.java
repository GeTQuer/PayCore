package com.getquer.paycore.transfer_service.outbox;

import com.getquer.paycore.transfer_service.dto.PaymentCommandMessage;
import com.getquer.paycore.transfer_service.dto.request.TransferCommand;
import com.getquer.paycore.transfer_service.exception.OutboxRegistrationException;
import com.getquer.paycore.transfer_service.repository.OutboxEventRepository;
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

    @Transactional(propagation = Propagation.MANDATORY)
    public void register(TransferCommand command) {
        PaymentCommandMessage message = new PaymentCommandMessage(
                UUID.randomUUID(),
                command.operationId(),
                command.operationType(),
                command.senderUuid(),
                command.recipientUuid(),
                command.amount(),
                Instant.now()
        );

        String payload;
        try {
            payload = objectMapper.writeValueAsString(message);
        } catch (Exception e) {
            throw new OutboxRegistrationException("Не удалось сериализовать событие для operationId=" + command.operationId(), e);
        }

        log.info("Регистрация исходящего события eventId={}, operationId={}", message.eventId(), message.operationId());
        int savedOutbox= outboxRepository.registerEvent(message, TOPIC, payload);


        if (savedOutbox != 1){
            log.info("Операцию operationId = {} не удалось сохранить для отправки", command.operationId());
            throw new OutboxRegistrationException(
                    "Не удалось зарегистрировать исходящее событие"
            );
        }

    }
}
