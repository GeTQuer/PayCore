package com.getquer.paycore.payment_service.inbox.processor;

import com.getquer.paycore.payment_service.PaymentCommand;
import com.getquer.paycore.payment_service.account.service.AccountService;
import com.getquer.paycore.payment_service.inbox.PaymentCommandMessage;
import com.getquer.paycore.payment_service.inbox.repository.InboxEventRepository;
import com.getquer.paycore.payment_service.outbox.OutboxService;
import com.getquer.paycore.payment_service.outbox.PaymentResultStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Slf4j
@RequiredArgsConstructor
public class InboxExecutionService {

    private final InboxEventRepository eventRepository;
    private final AccountService accountService;
    private final OutboxService outboxService;

    @Transactional
    public void execute(PaymentCommandMessage message) {

        int updated = eventRepository.markProcessing(
                message.eventId()
        );

        if (updated == 0) {
            log.debug("Входящее событие уже обработано или не готово к обработке: eventId={}", message.eventId());
            return;
        }

        PaymentCommand command = new PaymentCommand(
                message.operationId(),
                message.operationType(),
                message.senderUuid(),
                message.recipientUuid(),
                message.amount(),
                message.currency()
        );

        accountService.execute(command);

        outboxService.registerEvent(
                message.eventId(),
                message.operationId(),
                PaymentResultStatus.SUCCESS.name(),
                null
        );

        if (eventRepository.markProcessed(message.eventId()) != 1) {
            throw new IllegalStateException(
                    "Не удалось отметить входящее событие как обработанное: eventId=" + message.eventId()
            );
        }

        log.info("Входящее событие обработано: eventId={}, operationId={}", message.eventId(), message.operationId());
    }
}
