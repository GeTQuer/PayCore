package com.getquer.paycore.transfer_service.outbox;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

@Slf4j
@Component
public class OutboxRetryScheduler {

    private final OutboxRetryPublish outboxRetryPublish;
    private final Executor retryExecutor;

    public OutboxRetryScheduler(
            OutboxRetryPublish outboxRetryPublish,
            @Qualifier("outboxRetryExecutor") Executor retryExecutor
    ) {
        this.outboxRetryPublish = outboxRetryPublish;
        this.retryExecutor = retryExecutor;
    }

    @Scheduled(fixedDelay = 10_000, scheduler = "outboxTaskScheduler")
    public void processRetries() {
        CompletableFuture<?>[] tasks = new CompletableFuture[OutboxSchedulerConfig.RETRY_WORKERS];

        for (int i = 0; i < tasks.length; i++) {
            tasks[i] = CompletableFuture.runAsync(this::runWorker, retryExecutor);
        }

        CompletableFuture.allOf(tasks).join();
    }

    private void runWorker() {
        try {
            outboxRetryPublish.publishRetries();
        } catch (Exception e) {
            log.error("Непредвиденная ошибка в воркере повторной публикации outbox", e);
        }
    }
}
