package com.fuchang.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.datatype.jsr310.ser.LocalDateTimeSerializer;
import com.fuchang.config.EventCacheProperties;
import com.fuchang.common.BusinessException;
import com.fuchang.dto.HotEventCache;
import com.fuchang.dto.CacheLookup;
import com.fuchang.dto.LocalEventCache;
import com.fuchang.service.cache.EventLocalCache;
import com.fuchang.mapper.EventMapper;
import com.fuchang.service.IEventCacheService;
import com.fuchang.vo.EventVO;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.redisson.client.RedisException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class EventCacheServiceImpl implements IEventCacheService {
    private static final Logger LOG = LoggerFactory.getLogger(EventCacheServiceImpl.class);
    // 空字符串表示数据库中确实不存在；null 表示 Redis 中没有这个 Key。
    private static final String NULL_VALUE = "";
    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private final EventMapper eventMapper;
    private final EventCacheProperties properties;
    private final RedissonClient redisson;
    private final ThreadPoolTaskExecutor rebuildExecutor;
    private final Clock clock;
    private final EventLocalCache localCache;
    private final Set<Long> pendingRebuilds = ConcurrentHashMap.newKeySet();
    private static final DefaultRedisScript<Long> WRITE_CACHE = script("event-cache-write.lua");
    private static final DefaultRedisScript<Long> INVALIDATE_CACHE = script("event-cache-invalidate.lua");

    public EventCacheServiceImpl(StringRedisTemplate redis, ObjectMapper objectMapper,
                                 EventMapper eventMapper, EventCacheProperties properties,
                                 RedissonClient redisson,
                                 @Qualifier("eventCacheRebuildExecutor") ThreadPoolTaskExecutor rebuildExecutor,
                                 Clock clock) {
        this.redis = redis;
        // HTTP 响应将本地时间输出为 +08:00；内部缓存使用可往返解析的本地时间。
        // 复制后只修改缓存序列化器，不影响前端收到的时间格式。
        this.objectMapper = objectMapper.copy().registerModule(new SimpleModule("event-cache-time")
                .addSerializer(LocalDateTime.class, new LocalDateTimeSerializer(DateTimeFormatter.ISO_LOCAL_DATE_TIME)));
        this.eventMapper = eventMapper;
        this.properties = properties;
        this.redisson = redisson;
        this.rebuildExecutor = rebuildExecutor;
        this.clock = clock;
        this.localCache = new EventLocalCache(properties, clock);
    }

    /**
     * 按 Cache Aside 读取基础详情：命中直接返回，未命中才竞争 Redisson 重建锁。
     * 空字符串表示不存在；仅缓存已发布活动，草稿不进入公共缓存。
     * 实际数据库事务内绕过缓存，防止共享未提交数据；此方法不负责访问权限检查。
     */
    @Override
    public EventVO getDetail(long id) {
        // 创建等写事务内读取自己的未提交数据时，不读写公共缓存。
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            return eventMapper.selectDetail(id);
        }
        // 一级缓存只放热门新鲜基础快照；反序列化后每个请求独占自己的对象。
        LocalEventCache local = localCache.get(id);
        if (local != null) {
            try {
                EventVO snapshot = objectMapper.readValue(local.getJson(), EventVO.class);
                if (validEvent(id, snapshot)) {
                    LOG.debug("活动详情 Caffeine 命中，eventId={}", id);
                    return snapshot;
                }
            } catch (JsonProcessingException error) {
                LOG.warn("本地活动快照无效，转读 Redis，eventId={}", id);
            }
            localCache.invalidate(id);
        }
        CacheLookup first = readCache(id);
        if (first.isHit()) {
            if (first.isExpired()) scheduleRebuild(id);
            return first.getEvent();
        }
        return rebuildSynchronously(id, false);
    }

    /** 普通未命中、热门缓存缺失时沿用第二步；预热时也可同步刷新逻辑过期数据。 */
    private EventVO rebuildSynchronously(long id, boolean refreshExpired) {
        RLock lock = redisson.getLock(properties.getLockKeyPrefix() + id);
        boolean acquired = false;
        try {
            LOG.debug("活动详情缓存未命中，尝试获取重建锁，eventId={}", id);
            // 这个重载只设置等锁时长，不设置 leaseTime，启用 Redisson 看门狗续期。
            acquired = lock.tryLock(properties.getLockWaitMillis(), TimeUnit.MILLISECONDS);
            if (!acquired) {
                // 临界时刻可能刚好完成重建，再读一次缓存，而不是绕过锁直接查库。
                CacheLookup last = readCache(id);
                if (last.isHit()) {
                    if (last.isExpired()) scheduleRebuild(id);
                    return last.getEvent();
                }
                LOG.warn("活动详情等待重建超时，eventId={}", id);
                throw new BusinessException(503, "活动详情正在加载，请稍后重试");
            }
            LOG.debug("已获取活动详情重建锁，二次检查缓存，eventId={}", id);
            // 等锁期间其他请求可能已经写好缓存；获取锁不等于一定需要查库。
            CacheLookup second = readCache(id);
            // 预热名单已确认数据库存在；若仍残留“新增前”的空值标记，也要强制加载。
            if (second.isHit() && (!refreshExpired || (!second.isExpired() && second.getEvent() != null))) {
                if (second.isExpired()) scheduleRebuild(id);
                return second.getEvent();
            }
            return loadAndCache(id);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new BusinessException(503, "活动详情加载已中断，请稍后重试");
        } catch (RedisException error) {
            LOG.warn("活动详情重建锁服务不可用，eventId={}", id);
            throw new BusinessException(503, "活动详情缓存服务暂时不可用，请稍后重试");
        } finally {
            if (acquired) releaseLock(lock, id);
        }
    }

    /** 区分未命中和空值命中；坏 JSON 当作未命中，由锁持有者重新加载。 */
    private CacheLookup readCache(long id) {
        long observedGeneration = localCache.generation();
        String key = properties.getKeyPrefix() + id;
        try {
            String json = redis.opsForValue().get(key);
            if (NULL_VALUE.equals(json)) {
                LOG.debug("活动详情命中空值缓存，eventId={}", id);
                return new CacheLookup(true, null, false);
            }
            if (json != null) {
                try {
                    if (properties.isHot(id)) {
                        HotEventCache hot = objectMapper.readValue(json, HotEventCache.class);
                        if (hot != null && validEvent(id, hot.data()) && hot.expireAt() > 0 && hot.staleUntil() >= hot.expireAt()) {
                            long now = clock.millis();
                            if (now < hot.staleUntil()) {
                                boolean expired = now >= hot.expireAt();
                                // 逻辑过期旧值只能走原来的“返回旧值 + 后台重建”，不能进入 L1。
                                if (!expired) {
                                    localCache.put(id, objectMapper.writeValueAsString(hot.data()),
                                            hot.expireAt(), observedGeneration);
                                }
                                LOG.debug("热门详情缓存命中，eventId={}，逻辑过期={}", id, expired);
                                return new CacheLookup(true, hot.data(), expired);
                            }
                            LOG.debug("热门详情超过旧值使用上限，转为同步重建，eventId={}", id);
                        }
                    } else {
                        EventVO cached = objectMapper.readValue(json, EventVO.class);
                        if (validEvent(id, cached)) {
                            LOG.debug("活动详情 Redis 命中，eventId={}", id);
                            return new CacheLookup(true, cached, false);
                        }
                    }
                    LOG.warn("活动详情缓存内容无效，重新加载，eventId={}", id);
                } catch (JsonProcessingException error) {
                    LOG.warn("活动详情缓存 JSON 无效，重新加载，eventId={}", id);
                }
                // 此处不直接删除，避免无锁读者误删其他线程刚重建的缓存。
            }
        } catch (DataAccessException error) {
            // 本阶段优先保护数据库；Redis 故障时不放任所有请求同时回源。
            LOG.warn("活动详情缓存读取失败，拒绝无锁回源，eventId={}", id);
            throw new BusinessException(503, "活动详情缓存服务暂时不可用，请稍后重试");
        }
        return new CacheLookup(false, null, false);
    }

    /** 数据有效性与客户端无关；不把草稿、错误 ID 或不完整内容当作公开缓存。 */
    private boolean validEvent(long id, EventVO event) {
        return event != null && Long.valueOf(id).equals(event.getId()) && "PUBLISHED".equals(event.getStatus());
    }

    /**
     * 持锁线程先记录失效版本，再查询数据库，最后比较版本并写入。
     * 编辑提交期间若推进了版本，旧查询不能重新填回已失效的缓存。
     */
    private EventVO loadAndCache(long id) {
        long observedGeneration = localCache.generation();
        String revision;
        try {
            revision = redis.opsForValue().get(revisionKey(id));
        } catch (DataAccessException error) {
            throw new BusinessException(503, "活动详情缓存服务暂时不可用，请稍后重试");
        }
        if (revision == null) revision = "0";
        LOG.debug("持有重建锁，查询活动基础详情数据库，eventId={}", id);
        EventVO event = eventMapper.selectDetail(id);
        try {
            String payload;
            long ttlMillis;
            long logicalExpireAt = 0;
            if (event == null) {
                payload = NULL_VALUE;
                ttlMillis = properties.getNullTtlSeconds() * 1000L;
            } else if ("PUBLISHED".equals(event.getStatus())) {
                event.setHot(properties.isHot(id));
                if (properties.isHot(id)) {
                    long expireAt = clock.millis() + properties.getHotLogicalTtlSeconds() * 1000L;
                    logicalExpireAt = expireAt;
                    long staleUntil = expireAt + properties.getHotMaxStaleSeconds() * 1000L;
                    payload = objectMapper.writeValueAsString(new HotEventCache(event, expireAt, staleUntil));
                    ttlMillis = (properties.getHotLogicalTtlSeconds() + (long) properties.getHotMaxStaleSeconds()) * 1000L;
                } else {
                    payload = objectMapper.writeValueAsString(event);
                    ttlMillis = (properties.getTtlSeconds()
                            + ThreadLocalRandom.current().nextLong((long) properties.getJitterSeconds() + 1)) * 1000L;
                }
            } else {
                evict(id);
                LOG.debug("未发布活动不写入公共缓存，eventId={}", id);
                return event;
            }
            Long written = redis.execute(WRITE_CACHE, List.of(cacheKey(id), revisionKey(id)), revision,
                    payload, String.valueOf(ttlMillis));
            if (Long.valueOf(1).equals(written)) {
                // Redis CAS 成功才允许填 L1；本地代次还要再检查，二者各保护一层。
                if (logicalExpireAt > 0) {
                    localCache.put(id, objectMapper.writeValueAsString(event), logicalExpireAt, observedGeneration);
                }
                LOG.debug("写入活动详情缓存，eventId={}，热门={}，ttl={}毫秒", id, properties.isHot(id), ttlMillis);
            } else {
                LOG.debug("活动在查询期间已被更新，跳过旧值回填，eventId={}", id);
            }
        } catch (DataAccessException | JsonProcessingException error) {
            LOG.warn("活动详情缓存写入失败，直接返回数据库结果，eventId={}", id);
        }
        return event;
    }

    /**
     * 逻辑过期有旧值可返回，调用方不等待 SQL。进程内集合防止相同 ID 重复排队，
     * 后台线程自己获取/释放 Redisson 锁，跨实例重建由该锁协调。
     */
    private void scheduleRebuild(long id) {
        if (!pendingRebuilds.add(id)) return;
        try {
            rebuildExecutor.execute(() -> rebuildInBackground(id));
        } catch (RejectedExecutionException error) {
            pendingRebuilds.remove(id);
            LOG.warn("热门重建队列已满，暂时返回旧值，eventId={}", id);
        }
    }

    /** 后台仅立即尝试锁，不为热门旧值请求排队等锁；失败保留旧值供后续请求重试。 */
    private void rebuildInBackground(long id) {
        RLock lock = null;
        boolean acquired = false;
        try {
            if (!properties.isHot(id)) return;
            lock = redisson.getLock(properties.getLockKeyPrefix() + id);
            acquired = lock.tryLock(0, TimeUnit.MILLISECONDS);
            if (!acquired) return;
            CacheLookup latest = readCache(id);
            if (latest.isHit() && !latest.isExpired()) return;
            LOG.debug("后台刷新热门活动详情，eventId={}", id);
            loadAndCache(id);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            LOG.warn("热门活动后台重建被中断，eventId={}", id);
        } catch (RuntimeException error) {
            LOG.warn("热门活动后台重建失败，保留旧值至使用上限，eventId={}", id);
        } finally {
            if (acquired) releaseLock(lock, id);
            pendingRebuilds.remove(id);
        }
    }

    /** 应用就绪后同步预热有限的精选活动，单个失败不会阻止其他活动预热。 */
    @Override
    public void warmHotEvents() {
        if (properties.getHotEventIds() == null || properties.getHotEventIds().isEmpty()) return;
        List<Long> ids;
        try {
            ids = eventMapper.selectWarmupIds(properties.getHotEventIds(), LocalDateTime.now(clock));
        } catch (RuntimeException error) {
            LOG.warn("热门活动预热查询失败，后续请求仍可按需加载");
            return;
        }
        for (Long id : ids) {
            try {
                rebuildSynchronously(id, true);
                LOG.info("热门活动详情预热完成，eventId={}", id);
            } catch (RuntimeException error) {
                LOG.warn("热门活动详情预热失败，后续请求按需加载，eventId={}", id);
            }
        }
    }

    private String cacheKey(long id) {
        return properties.getKeyPrefix() + id;
    }

    /** 小型失效计数独立于内容 TTL，不主动过期，避免旧查询遇到版本重置后误写。 */
    private String revisionKey(long id) {
        return properties.getKeyPrefix() + "revision:" + id;
    }

    private static DefaultRedisScript<Long> script(String filename) {
        DefaultRedisScript<Long> script = new DefaultRedisScript<>();
        script.setLocation(new ClassPathResource("lua/" + filename));
        script.setResultType(Long.class);
        return script;
    }

    /** 当前持锁线程在 finally 中释放；失败只记录日志，避免覆盖原业务异常。 */
    private void releaseLock(RLock lock, long id) {
        try {
            if (lock.isHeldByCurrentThread()) {
                lock.unlock();
                LOG.debug("释放活动详情重建锁，eventId={}", id);
            } else {
                LOG.warn("活动详情重建锁所有权已丢失，eventId={}", id);
            }
        } catch (RedisException | IllegalMonitorStateException error) {
            LOG.warn("活动详情重建锁释放失败，eventId={}", id);
        }
    }

    /**
     * 有事务时注册提交成功后的删除回调；没有事务时立即删除。
     * 事务回滚不执行回调，避免在数据库提交前清除缓存。
     */
    @Override
    public void evictAfterCommit(long id) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                /** 数据库事务提交成功后执行，真正删除对应的详情缓存。 */
                @Override
                public void afterCommit() {
                    evict(id);
                }
            });
        } else {
            evict(id);
        }
    }

    /** 删除一个活动的缓存；失败时记录警告，当前阶段依靠 TTL 兜底。 */
    private void evict(long id) {
        localCache.invalidate(id);
        try {
            redis.execute(INVALIDATE_CACHE, List.of(cacheKey(id), revisionKey(id)));
            LOG.debug("删除活动详情缓存并推进失效版本，eventId={}", id);
        } catch (DataAccessException error) {
            // 数据库已经提交，不能声称业务回滚；当前阶段依靠 TTL 兜底。
            LOG.warn("活动详情缓存失效失败，等待 TTL 过期，eventId={}", id);
        } finally {
            // 删除执行期间读到旧 Redis 的线程，也不能在删除后填回本地缓存。
            localCache.invalidate(id);
        }
    }
}
