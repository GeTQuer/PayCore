package com.getquer.paycore.payment_service.outbox;


import com.getquer.paycore.payment_service.common.enums.Currency;
import com.getquer.paycore.payment_service.operation.enums.OperationType;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.getquer.paycore.payment_service.outbox.repository.OutboxEntity;
import com.getquer.paycore.payment_service.outbox.repository.OutboxRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Service
@Slf4j
@RequiredArgsConstructor
public class OutboxPublisher {
    private static final String TOPIC = "payment-results";


    private final KafkaTemplate<String,String> kafkaTemplate;
    private final OutboxRepository outboxRepository;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transactionTemplate;

    public void publish(){
        List<OutboxEntity> events = transactionTemplate.execute(e->{
            var finded = outboxRepository.findToPublish(); // claim 60 seconds

            return finded;
        });
        if (events == null || events.isEmpty())
            return;
        
        log.info("Начинаем публикацию событий");
        for (OutboxEntity event: events){
            var result = new PaymentResult(
                    event.getEventId(),
                    event.getOperationId(),
                    event.getStatus(),
                    event.getLastError(),
                    event.getOperationType(),
                    event.getSenderOwnerId(),
                    event.getRecipientOwnerId(),
                    event.getAmount(),
                    event.getCurrency(),
                    event.getErrorCode()
            );
            String payload;
            try {
                payload = objectMapper.writeValueAsString(result);
            } catch (JacksonException e) {
                log.error("Ошибка сериализации события: eventId={}", event.getEventId(), e);
                continue;
            }
            try{

                kafkaTemplate.send(
                        TOPIC,
                        event.getOperationId().toString(),
                        payload
                ).get(2, TimeUnit.SECONDS);
                //Добавить ретраи для упавших событий (сетевой сбой, сервис упал)
            }catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (ExecutionException | TimeoutException | RuntimeException e) {
                log.warn("Нет подтверждения публикации: eventId={}", event.getEventId(), e);
                return;
            }

            try {
                Integer updated = transactionTemplate.execute(
                        // снимаем claim 60 seconds
                        status -> outboxRepository.markPublishedAt(event.getEventId(),event.getLockedUntil())
                );
                if (Integer.valueOf(1).equals(updated)) {
                    log.info("Результат опубликован: eventId={}", event.getEventId());
                } else {
                    log.debug("Метка публикации не обновилась: eventId={}", event.getEventId());
                }
            } catch (DataAccessException e) {
                log.error("Kafka подтвердила отправку, но метка не записалась: eventId={}",
                        event.getEventId(), e);
                return;
            }
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    private record PaymentResult(
            UUID eventId,
            UUID operationId,
            PaymentResultStatus status,
            String lastError,
            OperationType operationType,
            UUID senderOwnerId,
            UUID recipientOwnerId,
            BigDecimal amount,
            Currency currency,
            String errorCode
    ) {}
}
