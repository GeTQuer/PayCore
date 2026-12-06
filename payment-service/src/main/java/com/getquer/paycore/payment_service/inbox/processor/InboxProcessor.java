package com.getquer.paycore.payment_service.inbox.processor;

import com.getquer.paycore.payment_service.inbox.PaymentCommandMessage;
import com.getquer.paycore.payment_service.inbox.repository.InboxEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Component
@Slf4j
@RequiredArgsConstructor
public class InboxProcessor {

    private final InboxEventRepository eventRepository;
    private final InboxExecutionService executionService;

    public void process(PaymentCommandMessage message) {
        try {
            executionService.execute(message);
        } catch (Exception e) {
            log.error(
                    "Ошибка обработки входящего события: eventId={}, operationId={}",
                    message.eventId(),
                    message.operationId(),
                    e
            );
        }
    }

}
