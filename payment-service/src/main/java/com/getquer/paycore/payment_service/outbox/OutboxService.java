package com.getquer.paycore.payment_service.outbox;


import com.getquer.paycore.contracts.PaymentResultStatus;
import com.getquer.paycore.payment_service.operation.exceptions.IdempotencyConflictException;
import com.getquer.paycore.payment_service.outbox.repository.OutboxEntity;
import com.getquer.paycore.payment_service.outbox.repository.OutboxRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class OutboxService {
    private final OutboxRepository outboxRepository;

    @Transactional(propagation = Propagation.MANDATORY)
    public OutboxEntity registerEvent(UUID eventId, UUID operationId, String status, String errorCode) {
        var inserted = outboxRepository.registerEvent(eventId, operationId, status, errorCode);
        if (inserted.isPresent()) {
            return inserted.get();
        }

        OutboxEntity existing = outboxRepository.findByOperationId(operationId)
                .orElseThrow(() -> new IllegalStateException("Отсутствует результат для operationId=" + operationId));
        // A rejected duplicate must not replace an already committed payment result.
        if (PaymentResultStatus.FAILED.name().equals(status) && !eventId.equals(existing.getEventId())) {
            log.warn("Сохранён исходный результат операции {} для события {}, отклонено событие {}",
                    operationId, existing.getEventId(), eventId);
            return existing;
        }
        if (!existing.getStatus().name().equals(status)) {
            log.warn("Конфликт результата платежа: operationId={}, existingStatus={}, requestedStatus={}",
                    operationId, existing.getStatus(), status);
            throw new IdempotencyConflictException(operationId);
        }
        return existing;
    }
}
