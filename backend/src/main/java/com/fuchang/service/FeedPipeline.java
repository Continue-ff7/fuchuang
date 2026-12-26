package com.fuchang.service;

import com.fuchang.entity.Feed;
import java.nio.charset.StandardCharsets;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class FeedPipeline {
    private final StringRedisTemplate redis;

    public static String key(long userId) {
        return "fc:feed:inbox:" + userId;
    }

    /** 一批多个收件箱，共用一个连接提交命令。回调内不读取单条结果。 */
    public void write(Feed feed, List<Long> users) {
        byte[] member = feed.getId().toString().getBytes(StandardCharsets.UTF_8);
        List<Object> results = redis.executePipelined((RedisCallback<Object>) connection -> {
            for (long user : users) {
                byte[] inbox = key(user).getBytes(StandardCharsets.UTF_8);
                connection.zSetCommands().zAdd(inbox, feed.getPublishedAt(), member);
                // 重放也只删除未读快照，不直接添加未读成员，避免已读消息复活。
                String unread = "fc:feed:unread:" + user;
                connection.keyCommands().del(unread.getBytes(StandardCharsets.UTF_8),
                        (unread + ":loading").getBytes(StandardCharsets.UTF_8),
                        ("fc:feed:ready:" + user).getBytes(StandardCharsets.UTF_8));
            }
            return null;
        });
        // ZADD 返回 false 表示成员已存在，重放时属于正常结果，不能当作失败。
        if (results.size() != users.size() * 2 || results.stream().anyMatch(r -> !(r instanceof Boolean || r instanceof Number))) {
            throw new IllegalStateException("Redis 批量写入回执不完整");
        }
    }
}
