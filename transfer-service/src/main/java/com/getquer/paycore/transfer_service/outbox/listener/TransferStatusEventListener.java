package com.getquer.paycore.transfer_service.outbox.listener;

import com.getquer.paycore.transfer_service.exception.TransferNotFoundException;
import com.getquer.paycore.transfer_service.outbox.events.OutboxFailedEvent;
import com.getquer.paycore.transfer_service.outbox.events.OutboxPublishedEvent;
import com.getquer.paycore.transfer_service.repository.TransferRepository;
import com.getquer.paycore.transfer_service.status.TransferStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;


@Component
@RequiredArgsConstructor
@Slf4j
public class TransferStatusEventListener {

    private final TransferRepository transferRepository;

    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void markFailed(OutboxFailedEvent failedEvent){
        if (!"payment-commands".equals(failedEvent.topic())){
            return;
        }
        log.warn(
                "Не смогли опубликовать событие = {} для операции = {}",
                failedEvent.eventId(),
                failedEvent.operationId()
        );
        transferRepository.markDone(
                TransferStatus.FAILED.name(),
                failedEvent.operationId(),
                failedEvent.lastError()
        );
    }


    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void handle(OutboxPublishedEvent event) {

        if (!"payment-commands".equals(event.topic())) {
            return;
        }

        int updated = transferRepository.markInProgress(
                event.operationId()
        );

        if (updated == 1) {
            log.info("Событие OutboxEvent = {}: operationId = {} перешла в статус IN_PROGRESS",
                    event.eventId(), event.operationId());
            return;
        }

        TransferStatus currentStatus = transferRepository
                .findStatusByOperationId(event.operationId())
                .orElseThrow(() -> new TransferNotFoundException(
                        "Transfer not found: " + event.operationId()
                ));
        switch (currentStatus) {
            case IN_PROGRESS, SUCCESS, FAILED ->
                    log.info(
                            "Переход в IN_PROGRESS пропущен: operationId={}, currentStatus={}",
                            event.operationId(),
                            currentStatus
                    );

            default -> throw new IllegalStateException(
                    "Неожиданное состояние Transfer: " + currentStatus
            );
        }

    }
}