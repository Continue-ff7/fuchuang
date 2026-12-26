package com.fuchang.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fuchang.common.BusinessException;
import com.fuchang.entity.Feed;
import com.fuchang.mapper.FeedMapper;
import com.fuchang.service.IFeedService;
import com.fuchang.vo.FeedItem;
import com.fuchang.vo.FeedPage;
import java.time.Clock;
import java.util.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations.TypedTuple;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import com.fuchang.service.IFeedPushService;
import com.fuchang.service.FeedCardCache;
import com.fuchang.service.FeedInboxIndex;
import static com.fuchang.service.FeedPipeline.key;

@Slf4j
@Service
@RequiredArgsConstructor
public class FeedServiceImpl extends ServiceImpl<FeedMapper, Feed> implements IFeedService {
    private final IFeedPushService tasks;
    private final FeedCardCache cards;
    private final FeedInboxIndex index;
    private final Clock clock;
    private final StringRedisTemplate redis;

    /** 强制加入发布事务。写库失败时活动、动态、收件记录一起回滚。 */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void publish(long eventId, long organizerId) {
        Feed feed = new Feed();
        feed.setEventId(eventId);
        feed.setOrganizerId(organizerId);
        feed.setPublishedAt(clock.millis());
        save(feed);
        // 冻结收件人和创建待发任务同事务提交，避免消息先到、任务还不存在。
        int total = baseMapper.deliver(feed);
        if (total > 0) tasks.create(feed.getId(), total);
    }

    @Override
    public FeedPage inbox(long userId, long maxTime, long offset, int size) {
        if (maxTime < 0 || maxTime > 9007199254740991L || offset < 0 || offset > Integer.MAX_VALUE
                || size < 1 || size > 30) {
            throw new BusinessException(400, "分页参数无效，每页可读取 1 到 30 条动态");
        }
        try {
            String key = key(userId);
            index.ensure(userId);
            return scroll(userId, key, maxTime, offset, size);
        } catch (DataAccessException error) {
            log.warn("读取关注动态失败，userId={}", userId, error);
            throw new BusinessException(503, "动态暂时无法加载，请稍后重试");
        }
    }

    /** 按 Redis 返回顺序扫描。额外找到一条可见记录才判定有下一页，不消费这条记录。 */
    private FeedPage scroll(long user, String key, long maxTime, long offset, int size) {
        List<FeedItem> items = new ArrayList<>();
        int batchSize = Math.max(20, size + 1);
        while (true) {
            var tuples = redis.opsForZSet().reverseRangeByScoreWithScores(key, 0, maxTime, offset, batchSize);
            if (tuples == null || tuples.isEmpty()) break;
            List<Long> ids = tuples.stream().map(t -> Long.valueOf(t.getValue())).toList();
            // SQL IN 无顺序保证，批量查询后再按 ZSet 的顺序组装，过滤已取关的记录。
            Map<Long, FeedItem> visible = cards.visible(user, ids);
            for (TypedTuple<String> tuple : tuples) {
                FeedItem item = visible.get(Long.valueOf(tuple.getValue()));
                if (item != null && items.size() == size) {
                    return new FeedPage(items, maxTime, offset, true);
                }
                // 包含上界：同分时累加已扫描数，遇到更早的一毫秒从 1 开始。
                // 即使已取关也要推进游标，否则下一轮仍会扫描到它。
                long score = tuple.getScore().longValue();
                offset = score == maxTime ? offset + 1 : 1;
                maxTime = score;
                if (item != null) items.add(item);
            }
            if (tuples.size() < batchSize) break;
        }
        return new FeedPage(items, maxTime, offset, false);
    }
}
