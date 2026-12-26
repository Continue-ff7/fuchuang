package com.fuchang.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Configuration
public class FeedStreamConfig {
    /** 通知与 MQ 投递隔离，慢浏览器不占用消费线程。 */
    @Bean
    public ThreadPoolTaskExecutor feedStreamExecutor() {
        var pool = new ThreadPoolTaskExecutor();
        pool.setCorePoolSize(2);
        pool.setMaxPoolSize(8);
        pool.setQueueCapacity(512);
        pool.setThreadNamePrefix("feed-sse-");
        return pool;
    }
}
