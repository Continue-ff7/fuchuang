package com.fuchang.service.cache;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.fuchang.config.EventCacheProperties;
import com.fuchang.dto.LocalEventCache;
import java.time.Clock;
import java.time.Duration;

/** 每个 EventCacheService 实例拥有一份，不跨进程共享；Redis 仍是公共缓存层。 */
public class EventLocalCache {
    private final Cache<Long, LocalEventCache> cache;
    private final EventCacheProperties properties;
    private final Clock clock;
    // 本进程失效代次：阻止失效前开始的查询，在失效后回填本地旧值。
    // 和 Redis 的“每个活动失效版本”不同；全局计数不会随活动数量增长。
    private long generation;

    public EventLocalCache(EventCacheProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
        this.cache = Caffeine.newBuilder()
                .maximumSize(properties.getLocalMaximumSize())
                .expireAfterWrite(Duration.ofSeconds(properties.getLocalTtlSeconds()))
                .recordStats()
                .build();
    }

    /** 只允许热门活动使用一级缓存；每次命中还检查绝对截止时间。 */
    public synchronized LocalEventCache get(long id) {
        if (!properties.isLocalEnabled() || !properties.isHot(id)) return null;
        LocalEventCache entry = cache.getIfPresent(id);
        if (entry != null && clock.millis() >= entry.getUsableUntil()) {
            cache.invalidate(id);
            return null;
        }
        return entry;
    }

    /** 在读取 Redis/数据库之前记录，不能查询结束后才记录。 */
    public synchronized long generation() {
        return generation;
    }

    /** 检查代次与写入处在同一个监视器中，避免检查通过后被失效操作穿插。 */
    public synchronized void put(long id, String json, long logicalExpireAt, long observedGeneration) {
        if (!properties.isLocalEnabled() || !properties.isHot(id) || observedGeneration != generation) return;
        long deadline = Math.min(logicalExpireAt, clock.millis() + properties.getLocalTtlSeconds() * 1000L);
        if (deadline > clock.millis()) cache.put(id, new LocalEventCache(json, deadline));
    }

    /** Redis 失效前后各执行一次，阻止跨越失效窗口的本地回填。 */
    public synchronized void invalidate(long id) {
        generation++;
        cache.invalidate(id);
    }
}
