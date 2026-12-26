package com.fuchang.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/** 逻辑过期的重建线程池独立且有界，避免请求高峰创建无限线程或任务。 */
@Configuration
public class EventCacheExecutorConfig {
    @Bean
    ThreadPoolTaskExecutor eventCacheRebuildExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(2);
        executor.setQueueCapacity(32);
        executor.setThreadNamePrefix("event-cache-rebuild-");
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(5);
        // 默认 AbortPolicy：队列满则拒绝，业务捕获后返回旧值，不用请求线程代替重建。
        return executor;
    }
}
