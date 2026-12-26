package com.fuchang;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fuchang.config.EventCacheProperties;
import com.fuchang.mapper.EventMapper;
import com.fuchang.service.cache.EventLocalCache;
import com.fuchang.service.impl.EventCacheServiceImpl;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.redisson.api.RedissonClient;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 用可控时钟验证时间边界，不用 Thread.sleep 等待缓存过期。 */
class EventLocalCacheTest {
    private final EventCacheProperties properties = new EventCacheProperties();
    private final AtomicLong now = new AtomicLong(100_000);
    private Clock clock;

    @BeforeEach
    void setup() {
        properties.setHotEventIds(List.of(6L));
        clock = mock(Clock.class);
        when(clock.millis()).thenAnswer(invocation -> now.get());
        when(clock.instant()).thenAnswer(invocation -> Instant.ofEpochMilli(now.get()));
        when(clock.getZone()).thenReturn(ZoneOffset.UTC);
    }

    @Test
    void localShortTtlIsNotExtendedByReads() {
        EventLocalCache cache = new EventLocalCache(properties, clock);
        cache.put(6, "snapshot", now.get() + 120_000, cache.generation());
        now.addAndGet(4_000);
        assertNotNull(cache.get(6));
        now.addAndGet(1_000);
        assertNull(cache.get(6));
    }

    @Test
    void localEntryCannotHideLogicalExpiry() {
        EventLocalCache cache = new EventLocalCache(properties, clock);
        cache.put(6, "snapshot", now.get() + 1_000, cache.generation());
        now.addAndGet(1_000);
        assertNull(cache.get(6));
        cache.put(6, "expired", now.get() - 1, cache.generation());
        assertNull(cache.get(6));
    }

    @Test
    void invalidationRejectsInFlightOldFillAndAllowsNewFill() {
        EventLocalCache cache = new EventLocalCache(properties, clock);
        long before = cache.generation();
        cache.put(6, "old", now.get() + 120_000, before);
        cache.invalidate(6);
        assertNull(cache.get(6));
        cache.put(6, "old query finished late", now.get() + 120_000, before);
        assertNull(cache.get(6));
        cache.put(6, "new", now.get() + 120_000, cache.generation());
        assertEquals("new", cache.get(6).getJson());
    }

    @Test
    void ordinaryAndDisabledLocalCachesAreSkipped() {
        EventLocalCache cache = new EventLocalCache(properties, clock);
        cache.put(7, "ordinary", now.get() + 120_000, cache.generation());
        assertNull(cache.get(7));
        properties.setLocalEnabled(false);
        cache.put(6, "disabled", now.get() + 120_000, cache.generation());
        assertNull(cache.get(6));
    }

    @Test
    @SuppressWarnings("unchecked")
    void hotLocalHitSkipsRedisAndReturnsIndependentObjectThenSchedulesAtLogicalExpiry() throws Exception {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        String key = properties.getKeyPrefix() + 6;
        String json = "{\"data\":{\"id\":6,\"title\":\"original\",\"status\":\"PUBLISHED\"},"
                + "\"expireAt\":101000,\"staleUntil\":401000}";
        when(values.get(key)).thenReturn(json);
        EventMapper mapper = mock(EventMapper.class);
        ThreadPoolTaskExecutor executor = mock(ThreadPoolTaskExecutor.class);
        EventCacheServiceImpl service = new EventCacheServiceImpl(redis, new ObjectMapper(), mapper,
                properties, mock(RedissonClient.class), executor, clock);
        var first = service.getDetail(6);
        first.setTitle("request mutation");
        first.setAvailableStock(999);
        var second = service.getDetail(6);
        assertEquals("original", second.getTitle());
        assertNull(second.getAvailableStock());
        assertNotSame(first, second);
        verify(values, times(1)).get(key);
        now.set(101_000);
        assertEquals("original", service.getDetail(6).getTitle());
        verify(values, times(2)).get(key);
        verify(executor).execute(any(Runnable.class));
        verifyNoInteractions(mapper);
    }

    @Test
    @SuppressWarnings("unchecked")
    void redisReadStartedBeforeInvalidationCannotRefillLocalOldValue() throws Exception {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        String key = properties.getKeyPrefix() + 6;
        String oldJson = "{\"data\":{\"id\":6,\"title\":\"old\",\"status\":\"PUBLISHED\"},"
                + "\"expireAt\":200000,\"staleUntil\":500000}";
        String newJson = oldJson.replace("old", "new");
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        when(values.get(key)).thenAnswer(invocation -> {
            entered.countDown();
            assertTrue(release.await(5, TimeUnit.SECONDS));
            return oldJson;
        }).thenReturn(newJson);
        EventCacheServiceImpl service = new EventCacheServiceImpl(redis, new ObjectMapper(),
                mock(EventMapper.class), properties, mock(RedissonClient.class),
                mock(ThreadPoolTaskExecutor.class), clock);
        var pool = Executors.newSingleThreadExecutor();
        try {
            var inFlight = pool.submit(() -> service.getDetail(6));
            assertTrue(entered.await(2, TimeUnit.SECONDS));
            service.evictAfterCommit(6);
            release.countDown();
            assertEquals("old", inFlight.get(2, TimeUnit.SECONDS).getTitle());
            assertEquals("new", service.getDetail(6).getTitle());
            assertEquals("new", service.getDetail(6).getTitle());
            verify(values, times(2)).get(key);
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
    }
}
