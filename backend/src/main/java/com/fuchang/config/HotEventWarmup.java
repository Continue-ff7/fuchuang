package com.fuchang.config;

import com.fuchang.service.IEventCacheService;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** 等演示数据等 ApplicationRunner 执行完毕后，再预热已发布、未结束的精选活动。 */
@Component
public class HotEventWarmup {
    private final IEventCacheService cache;
    private final EventCacheProperties properties;

    public HotEventWarmup(IEventCacheService cache, EventCacheProperties properties) {
        this.cache = cache;
        this.properties = properties;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void warmup() {
        if (properties.isWarmupEnabled()) cache.warmHotEvents();
    }
}
