package com.getquer.paycore.payment_service.inbox.service;

import com.getquer.paycore.payment_service.inbox.PaymentCommandMessage;
import com.getquer.paycore.payment_service.inbox.enums.InboxEventStatus;
import com.getquer.paycore.payment_service.inbox.repository.InboxEventRepository;
import com.getquer.paycore.payment_service.outbox.OutboxService;
import com.getquer.paycore.payment_service.outbox.PaymentResultStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
@RequiredArgsConstructor
public class InboxFailureService {

    private final InboxEventRepository eventRepository;
    private final OutboxService outboxService;

    @Transactional
    public Optional<InboxEventStatus> recordFailure(
            PaymentCommandMessage message, String error
    ) {
        var status = eventRepository.shouldRetry(message.eventId(), error);

        if (status.orElse(null) == InboxEventStatus.FAILED) {
            outboxService.registerEvent(
                    message.eventId(),
                    message.operationId(),
                    PaymentResultStatus.FAILED.name()
            );
        }

        return status;
    }
}