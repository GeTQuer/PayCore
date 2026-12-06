package com.getquer.paycore.payment_service.outbox;


import com.fasterxml.jackson.annotation.JsonInclude;
import com.getquer.paycore.payment_service.outbox.repository.OutboxEntity;
import com.getquer.paycore.payment_service.outbox.repository.OutboxRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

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

    @Transactional
    public void publish(){
        var events = outboxRepository.findToPublish();
        log.info("Начинаем публикацию событий");
        for (OutboxEntity event: events){
            var result = new PaymentResult(
                    event.getEventId(),
                    event.getOperationId(),
                    event.getStatus(),
                    event.getLastError()
            );
            try{
                String payload = objectMapper.writeValueAsString(result);

                kafkaTemplate.send(
                        TOPIC,
                        event.getOperationId().toString(),
                        payload
                ).get(5, TimeUnit.SECONDS);;

            }catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (ExecutionException | TimeoutException | RuntimeException e) {
                log.warn("Нет подтверждения публикации: eventId={}", event.getEventId(), e);
                return;
            }

            try {
                int updated = outboxRepository.markPublishedAt(event.getEventId());
                if (updated == 1) {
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
            String lastError
    ) {}
}
