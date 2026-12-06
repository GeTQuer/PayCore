package com.getquer.paycore.payment_service.inbox.processor;


import com.getquer.paycore.payment_service.inbox.PaymentCommandMessage;
import com.getquer.paycore.payment_service.inbox.entity.InboxEvent;
import com.getquer.paycore.payment_service.inbox.repository.InboxEventRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.concurrent.Executor;

@Component
@Slf4j
public class InboxRetryWorker {
    private final InboxEventRepository eventRepository;
    private final InboxProcessor inboxProcessor;
    private final ObjectMapper objectMapper;
    private final Executor inboxRetryExecutor;

    public InboxRetryWorker(
            InboxEventRepository eventRepository,
            InboxProcessor inboxProcessor,
            ObjectMapper objectMapper,
            @Qualifier("inboxRetryExecutor") Executor inboxRetryExecutor
    ) {
        this.eventRepository = eventRepository;
        this.inboxProcessor = inboxProcessor;
        this.objectMapper = objectMapper;
        this.inboxRetryExecutor = inboxRetryExecutor;
    }

    @Scheduled(fixedDelay = 5_000)
    public void processRetry() {
        List<InboxEvent> events = eventRepository.findToRetry();
        for (InboxEvent event : events) {
            try {
                inboxRetryExecutor.execute(() -> processEvent(event));
            } catch (TaskRejectedException e) {
                log.debug("Пул докатки отклонил задачу: eventId={}", event.getEventId());
                break;
            }
        }
    }

    private void processEvent(InboxEvent event) {
        PaymentCommandMessage message;
        try {
            message = objectMapper.readValue(event.getPayload(), PaymentCommandMessage.class);
        } catch (JacksonException e) {
            log.error("Не удалось прочитать payload из inbox: eventId={}", event.getEventId(), e);
            return;
        }

        inboxProcessor.process(message);
    }
}
