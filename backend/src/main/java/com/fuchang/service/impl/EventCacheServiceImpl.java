package com.fuchang.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.datatype.jsr310.ser.LocalDateTimeSerializer;
import com.fuchang.config.EventCacheProperties;
import com.fuchang.common.BusinessException;
import com.fuchang.mapper.EventMapper;
import com.fuchang.service.IEventCacheService;
import com.fuchang.vo.EventVO;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.redisson.client.RedisException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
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

    public EventCacheServiceImpl(StringRedisTemplate redis, ObjectMapper objectMapper,
                                 EventMapper eventMapper, EventCacheProperties properties,
                                 RedissonClient redisson) {
        this.redis = redis;
        // HTTP 响应将本地时间输出为 +08:00；内部缓存使用可往返解析的本地时间。
        // 复制后只修改缓存序列化器，不影响前端收到的时间格式。
        this.objectMapper = objectMapper.copy().registerModule(new SimpleModule("event-cache-time")
                .addSerializer(LocalDateTime.class, new LocalDateTimeSerializer(DateTimeFormatter.ISO_LOCAL_DATE_TIME)));
        this.eventMapper = eventMapper;
        this.properties = properties;
        this.redisson = redisson;
    }

    /**
     * 按 Cache Aside 读取基础详情：命中直接返回，未命中才竞争 Redisson 重建锁。
     * 空字符串表示不存在；仅缓存已发布活动，草稿不进入公共缓存。
     * 写事务内绕过缓存，防止共享未提交数据；此方法不负责访问权限检查。
     */
    @Override
    public EventVO getDetail(long id) {
        // 创建等写事务内读取自己的未提交数据时，不读写公共缓存。
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            return eventMapper.selectDetail(id);
        }
        CacheLookup first = readCache(id);
        if (first.hit()) return first.event();

        RLock lock = redisson.getLock(properties.getLockKeyPrefix() + id);
        boolean acquired = false;
        try {
            LOG.debug("活动详情缓存未命中，尝试获取重建锁，eventId={}", id);
            // 这个重载只设置等锁时长，不设置 leaseTime，启用 Redisson 看门狗续期。
            acquired = lock.tryLock(properties.getLockWaitMillis(), TimeUnit.MILLISECONDS);
            if (!acquired) {
                // 临界时刻可能刚好完成重建，再读一次缓存，而不是绕过锁直接查库。
                CacheLookup last = readCache(id);
                if (last.hit()) return last.event();
                LOG.warn("活动详情等待重建超时，eventId={}", id);
                throw new BusinessException(503, "活动详情正在加载，请稍后重试");
            }
            LOG.debug("已获取活动详情重建锁，二次检查缓存，eventId={}", id);
            // 等锁期间其他请求可能已经写好缓存；获取锁不等于一定需要查库。
            CacheLookup second = readCache(id);
            if (second.hit()) return second.event();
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
        String key = properties.getKeyPrefix() + id;
        try {
            String json = redis.opsForValue().get(key);
            if (NULL_VALUE.equals(json)) {
                LOG.debug("活动详情命中空值缓存，eventId={}", id);
                return new CacheLookup(true, null);
            }
            if (json != null) {
                try {
                    EventVO cached = objectMapper.readValue(json, EventVO.class);
                    if (cached != null && Long.valueOf(id).equals(cached.getId())
                            && "PUBLISHED".equals(cached.getStatus())) {
                        LOG.debug("活动详情 Redis 命中，eventId={}", id);
                        return new CacheLookup(true, cached);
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
        return new CacheLookup(false, null);
    }

    /** 仅由重建锁持有线程调用，保留第一步的空值缓存和随机 TTL。 */
    private EventVO loadAndCache(long id) {
        String key = properties.getKeyPrefix() + id;
        LOG.debug("持有重建锁，查询活动基础详情数据库，eventId={}", id);
        EventVO event = eventMapper.selectDetail(id);
        try {
            if (event == null) {
                redis.opsForValue().set(key, NULL_VALUE, Duration.ofSeconds(properties.getNullTtlSeconds()));
                LOG.debug("写入活动详情空值缓存，eventId={}，ttl={}秒", id, properties.getNullTtlSeconds());
            } else if ("PUBLISHED".equals(event.getStatus())) {
                long ttl = properties.getTtlSeconds()
                        + ThreadLocalRandom.current().nextLong((long) properties.getJitterSeconds() + 1);
                redis.opsForValue().set(key, objectMapper.writeValueAsString(event), Duration.ofSeconds(ttl));
                LOG.debug("写入活动详情缓存，eventId={}，ttl={}秒", id, ttl);
            } else {
                redis.delete(key);
                LOG.debug("未发布活动不写入公共缓存，eventId={}", id);
            }
        } catch (DataAccessException | JsonProcessingException error) {
            LOG.warn("活动详情缓存写入失败，直接返回数据库结果，eventId={}", id);
        }
        return event;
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

    /** hit=true 且 event=null 表示空值命中，不能当作未命中再次查库。 */
    private record CacheLookup(boolean hit, EventVO event) {}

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
        try {
            redis.delete(properties.getKeyPrefix() + id);
            LOG.debug("事务提交后删除活动详情缓存，eventId={}", id);
        } catch (DataAccessException error) {
            // 数据库已经提交，不能声称业务回滚；当前阶段依靠 TTL 兜底。
            LOG.warn("活动详情缓存失效失败，等待 TTL 过期，eventId={}", id);
        }
    }
}
