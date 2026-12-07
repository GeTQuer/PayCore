package com.getquer.paycore.transfer_service.outbox;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class OutboxScheduler {
    private final OutboxPublisher outboxPublisher;

    @Scheduled(fixedDelay = 10_000, scheduler = "outboxTaskScheduler")
    public void processOutbox() {
        outboxPublisher.publish();
    }
}