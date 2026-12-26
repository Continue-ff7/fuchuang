package com.fuchang.service;

import com.fuchang.common.BusinessException;
import com.fuchang.entity.Feed;
import com.fuchang.mapper.FeedMapper;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RedissonClient;
import org.springframework.data.redis.core.DefaultTypedTuple;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations.TypedTuple;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import static com.fuchang.service.FeedPipeline.key;

@Slf4j
@Component
@RequiredArgsConstructor
public class FeedInboxIndex {
    private final FeedMapper mapper;
    private final StringRedisTemplate redis;
    private final RedissonClient redisson;
    private final Set<Long> active = ConcurrentHashMap.newKeySet();

    /** 标记值为上次确认的收件数量。0 代表真正空箱，非零箱丢失会立刻触发重建。 */
    public void ensure(long user) {
        if (active.size() < 2000) active.add(user);
        if (!ready(user)) reconcile(user, false);
    }

    private boolean ready(long user) {
        String expected = redis.opsForValue().get("fc:feed:ready:" + user);
        return expected != null && expected.equals(String.valueOf(redis.opsForZSet().zCard(key(user))));
    }

    /** 双检锁避免并发回源，只追加原分数的成员，不清空 MQ 正在写入的集合。 */
    private void reconcile(long user, boolean audit) {
        var lock = redisson.getLock("fc:feed:repair:" + user);
        try {
            if (!lock.tryLock(2, TimeUnit.SECONDS)) throw new BusinessException(503, "收件箱正在恢复，请重试");
            try {
                if (!audit && ready(user)) return;
                long count = mapper.countInbox(user);
                if (!Objects.equals(redis.opsForZSet().zCard(key(user)), count)) rebuild(user);
                redis.opsForValue().set("fc:feed:ready:" + user, Long.toString(count), Duration.ofMinutes(10));
            } finally {
                lock.unlock();
            }
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new BusinessException(503, "收件箱恢复被中断");
        }
    }

    private void rebuild(long user) {
        long after = 0;
        while (true) {
            List<Feed> rows = mapper.history(user, after);
            if (rows.isEmpty()) return;
            Set<TypedTuple<String>> batch = new HashSet<>();
            for (Feed feed : rows) {
                batch.add(new DefaultTypedTuple<>(feed.getId().toString(), feed.getPublishedAt().doubleValue()));
            }
            redis.opsForZSet().add(key(user), batch);
            if (rows.size() < 500) return;
            after = rows.get(rows.size() - 1).getId();
        }
    }

    /** 每轮只抽取最近访问过的用户，其余箱子还有短期标记过期后的按需核对。 */
    @Scheduled(initialDelay = 300000, fixedDelay = 300000)
    public void audit() {
        for (Long user : active.stream().limit(50).toList()) {
            active.remove(user);
            try {
                reconcile(user, true);
            } catch (RuntimeException error) {
                log.warn("Feed 核对失败 user={}", user, error);
                break;
            }
        }
    }
}
