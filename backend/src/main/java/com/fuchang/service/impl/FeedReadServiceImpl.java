package com.fuchang.service.impl;

import com.fuchang.common.BusinessException;
import com.fuchang.entity.Feed;
import com.fuchang.event.EventVisibilityChanged;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.springframework.transaction.event.TransactionalEventListener;
import com.fuchang.mapper.FeedMapper;
import com.fuchang.service.FeedStreams;
import com.fuchang.service.IFeedReadService;
import java.time.Duration;
import java.util.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class FeedReadServiceImpl implements IFeedReadService {
    private final FeedMapper mapper;
    private final StringRedisTemplate redis;
    private final FeedStreams streams;
    private static final DefaultRedisScript<Long> FILL = new DefaultRedisScript<>();
    static {
        FILL.setLocation(new ClassPathResource("lua/feed-unread.lua"));
        FILL.setResultType(Long.class);
    }

    /** 以数据库 read_at 为准。未读超过 1000 时直接计数，不构造超大 Lua 参数。 */
    @Override
    public long unread(long user) {
        String key = "fc:feed:unread:" + user;
        try {
            Long count = redis.opsForZSet().zCard(key);
            if (count != null && count > 0) return count - 1; // 排除 _ready
            String token = UUID.randomUUID().toString();
            redis.opsForValue().set(key + ":loading", token, Duration.ofSeconds(30));
            List<Feed> rows = mapper.unread(user);
            if (rows.size() > 1000) return mapper.unreadTotal(user);
            List<String> args = new ArrayList<>();
            args.add(token);
            for (Feed row : rows) {
                args.add(row.getPublishedAt().toString());
                args.add(row.getId().toString());
            }
            Long stored = redis.execute(FILL, List.of(key, key + ":loading"), args.toArray());
            if (Long.valueOf(1).equals(stored)) return rows.size();
        } catch (DataAccessException error) {
            log.warn("未读缓存不可用，查询数据库 user={}", user, error);
        }
        return mapper.unreadTotal(user);
    }

    /** 单条 SQL 自动提交后才失效。只更新当前账号指定的未读行，重复上报不会覆盖首次阅读时间。 */
    @Override
    public void mark(long user, List<Long> ids) {
        if (ids == null || ids.isEmpty() || ids.size() > 30 || ids.stream().anyMatch(id -> id == null || id <= 0))
            throw new BusinessException(400, "一次提交 1 到 30 个有效动态 ID");
        if (mapper.markRead(user, ids) > 0) invalidate(user);
    }

    /** 公开状态变化后，按原始收件人分批清掉未读快照，保留历史阅读时间和排序。 */
    @TransactionalEventListener
    public void visibility(EventVisibilityChanged event) {
        try {
            Feed feed = mapper.selectOne(Wrappers.<Feed>lambdaQuery().eq(Feed::getEventId, event.eventId()));
            if (feed == null) return;
            long after = 0;
            while (true) {
                List<Long> users = mapper.recipients(feed.getId(), after, 500);
                if (users.isEmpty()) return;
                List<String> keys = new ArrayList<>();
                for (long user : users) {
                    keys.add("fc:feed:unread:" + user);
                    keys.add("fc:feed:unread:" + user + ":loading");
                }
                redis.delete(keys);
                for (long user : users) streams.changed(user, "sync");
                if (users.size() < 500) return;
                after = users.get(users.size() - 1);
            }
        } catch (RuntimeException error) {
            log.warn("活动可见性已提交，未读缓存等待 TTL，eventId={}", event.eventId(), error);
        }
    }

    @Override
    public void invalidate(long user) {
        String key = "fc:feed:unread:" + user;
        try {
            redis.delete(List.of(key, key + ":loading"));
        } catch (DataAccessException error) {
            log.warn("未读缓存等待过期 user={}", user, error);
        }
        streams.changed(user, "sync");
    }
}
