package com.getquer.paycore.payment_service.outbox;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class OutboxScheduler {
    private final OutboxPublisher outboxPublisher;

    @Scheduled(fixedDelayString = "${payment.outbox.delay-ms:10}")
    public void processOutbox() {
        outboxPublisher.publish();
    }
}
