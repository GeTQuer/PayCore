package com.getquer.paycore.transfer_service.outbox;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

@Component
public class OutboxScheduler {
    private final OutboxPublisher outboxPublisher;
    private final Executor executor;

    public OutboxScheduler(
            OutboxPublisher outboxPublisher,
            @Qualifier("outboxPublishExecutor") Executor executor
    ) {
        this.outboxPublisher = outboxPublisher;
        this.executor = executor;
    }

    @Scheduled(fixedDelay = 2, scheduler = "outboxTaskScheduler")
    public void processOutbox() {

        CompletableFuture<?>[] tasks = new CompletableFuture[OutboxSchedulerConfig.PUBLISH_WORKERS];

        for (int i = 0; i < tasks.length; i++) {
            tasks[i] = CompletableFuture.runAsync(outboxPublisher::publish, executor);
        }
        CompletableFuture.allOf(tasks).join();
    }
}
