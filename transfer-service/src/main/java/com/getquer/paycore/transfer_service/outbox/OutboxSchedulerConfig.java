package com.getquer.paycore.transfer_service.outbox;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

@Configuration
public class OutboxSchedulerConfig {

    public static final int PUBLISH_WORKERS = 4;
    public static final int RETRY_WORKERS = 4;

    @Bean("outboxTaskScheduler")
    public TaskScheduler outboxTaskScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(2);
        scheduler.setThreadNamePrefix("outbox-scheduler-");
        scheduler.setWaitForTasksToCompleteOnShutdown(true);
        scheduler.setAwaitTerminationSeconds(15);
        return scheduler;
    }

    @Bean
    public ThreadPoolTaskExecutor outboxPublishExecutor() {
        return workerPool(PUBLISH_WORKERS, "outbox-publish-");
    }

    @Bean
    public ThreadPoolTaskExecutor outboxRetryExecutor() {
        return workerPool(RETRY_WORKERS, "outbox-retry-");
    }

    private ThreadPoolTaskExecutor workerPool(int workers, String prefix) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(workers);
        executor.setMaxPoolSize(workers);
        executor.setQueueCapacity(workers * 2);
        executor.setThreadNamePrefix(prefix);
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(15);
        return executor;
    }
}
