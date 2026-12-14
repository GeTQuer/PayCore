package com.getquer.paycore.transfer_service.consumer;

import com.getquer.paycore.transfer_service.enums.Currency;
import com.getquer.paycore.transfer_service.enums.OperationType;
import com.getquer.paycore.transfer_service.exception.TransferNotFoundException;
import com.getquer.paycore.transfer_service.repository.TransferRepository;
import com.getquer.paycore.transfer_service.status.PaymentResultStatus;
import com.getquer.paycore.transfer_service.status.TransferStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.UUID;

@Component
@Slf4j
@RequiredArgsConstructor
public class PaymentResultListener {
    private final TransferRepository transferRepository;
    private final ObjectMapper objectMapper;

    @KafkaListener(
            topics = "${paycore.kafka.topics.payment-results:payment-results}",
            groupId = "${spring.kafka.consumer.group-id:transfer-service}"
    )
    @Transactional
    public void consume(ConsumerRecord<String, String> record){
        log.info(
                "Received payment result: topic={}, partition={}, offset={}, key={}",
                record.topic(),
                record.partition(),
                record.offset(),
                record.key()
        );
        PaymentResult result;
        try{
            result = objectMapper.readValue(record.value(), PaymentResult.class);
        } catch (JacksonException e) {
            throw new IllegalArgumentException("Неверный payload", e);
        }

        if (result.operationId() == null || result.status() == null) {
            throw new IllegalArgumentException("В payload отсутствуют обязательные поля operationId или status");
        }

        var transfer = transferRepository.findById(result.operationId())
                .orElseThrow(() -> new TransferNotFoundException(
                        "Операция с идентификатором " + result.operationId() + " не найдена"
                ));

        if (transfer.getStatus() == TransferStatus.SUCCESS || transfer.getStatus() == TransferStatus.FAILED) {
            log.info("Операция operationId={} уже в финальном статусе {}, пропускаем eventId={}",
                    result.operationId(), transfer.getStatus(), result.eventId());
            return;
        }

        int updated = transferRepository.markDone(
                result.status().toTransferStatus().name(),
                result.operationId(),
                result.errorCode() != null ? result.errorCode() : result.lastError()
        );
        log.info("Операция operationId={} завершена со статусом = {} (updated={})",
                result.operationId(), result.status(), updated);

    }
    public record PaymentResult(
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

    ){}
}

