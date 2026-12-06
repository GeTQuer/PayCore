package com.getquer.paycore.payment_service.inbox.listener;


import com.getquer.paycore.payment_service.inbox.PaymentCommandMessage;
import com.getquer.paycore.payment_service.inbox.processor.InboxProcessor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@RequiredArgsConstructor
@Slf4j
public class InboxRegisteredEventListener {
    private final InboxProcessor inboxProcessor;



    @Async("inboxExecutor")
    @TransactionalEventListener(
            phase = TransactionPhase.AFTER_COMMIT
    )
    public void handle(PaymentCommandMessage message){
        log.info("Регистрация inbox_event с id = {}",message.eventId());
        inboxProcessor.process(message);
    }

}
