package com.fuchang.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.fuchang.mapper.FeedMapper;
import com.fuchang.vo.FeedAccess;
import com.fuchang.vo.FeedItem;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.connection.ReturnType;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Slf4j
@Component
@RequiredArgsConstructor
public class FeedCardCache {
    private static final String DETAIL = "fc:feed:detail:";
    private static final String BRIEF = "fc:organizer:brief:";
    // 与 HTTP 时间格式隔离，保证 LocalDateTime 往返反序列化不改变时区。
    private static final ObjectMapper JSON = new ObjectMapper().registerModule(new JavaTimeModule());
    private static final DefaultRedisScript<Long> WRITE = script("event-cache-write.lua");
    private static final DefaultRedisScript<Long> EVICT = script("event-cache-invalidate.lua");
    private final FeedMapper mapper;
    private final StringRedisTemplate redis;

    private static DefaultRedisScript<Long> script(String name) {
        var script = new DefaultRedisScript<Long>();
        script.setLocation(new ClassPathResource("lua/" + name));
        script.setResultType(Long.class);
        return script;
    }

    /** 先做收件权限过滤，再分开查询活动、主办方，最后才合入用户字段。 */
    public Map<Long,FeedItem> visible(long user, List<Long> ids) {
        List<FeedAccess> rows = mapper.visible(user, ids);
        Map<Long,FeedItem> cards = batch(DETAIL, rows.stream().map(FeedAccess::getEventId).distinct().toList(),
                mapper::details, FeedItem::getEventId);
        Map<Long,FeedItem> people = batch(BRIEF, rows.stream().map(FeedAccess::getOrganizerId).distinct().toList(),
                mapper::organizers, FeedItem::getOrganizerId);
        Map<Long,FeedItem> result = new HashMap<>();
        for (FeedAccess row : rows) {
            FeedItem item = cards.get(row.getEventId());
            FeedItem author = people.get(row.getOrganizerId());
            if (item == null || author == null) continue;
            item.setId(row.getId());
            item.setPublishedAt(row.getPublishedAt());
            item.setOrganizerId(row.getOrganizerId());
            item.setNickname(author.getNickname());
            item.setAvatar(author.getAvatar());
            item.setUnread(row.isUnread());
            result.put(row.getId(), item);
        }
        return result;
    }

    /** MGET 同时读内容和失效版本。位置 2*i 是 JSON，2*i+1 是版本。 */
    private Map<Long,FeedItem> batch(String prefix, List<Long> ids,
            Function<List<Long>,List<FeedItem>> loader, Function<FeedItem,Long> idOf) {
        Map<Long,FeedItem> result = new HashMap<>();
        if (ids.isEmpty()) return result;
        List<String> keys = new ArrayList<>();
        for (Long id : ids) {
            keys.add(prefix + id);
            keys.add(prefix + id + ":rev");
        }
        List<String> values = redis.opsForValue().multiGet(keys);
        Map<Long,String> missing = new LinkedHashMap<>();
        for (int i = 0; i < ids.size(); i++) {
            Long id = ids.get(i);
            String json = values.get(2 * i);
            if (json != null) {
                try {
                    FeedItem item = JSON.readValue(json, FeedItem.class);
                    if (item != null && id.equals(idOf.apply(item))) {
                        result.put(id, item);
                        continue;
                    }
                } catch (JsonProcessingException badData) {
                    log.warn("Feed 缓存格式异常，回源 key={}", prefix + id);
                }
            }
            missing.put(id, Objects.requireNonNullElse(values.get(2 * i + 1), "0"));
        }
        if (missing.isEmpty()) return result;
        List<FeedItem> fresh = loader.apply(new ArrayList<>(missing.keySet()));
        for (FeedItem item : fresh) result.put(idOf.apply(item), item);
        if (!fresh.isEmpty()) fill(prefix, fresh, missing, idOf);
        return result;
    }

    /** Pipeline 减少逐条等待。每个 EVAL 独立比较回源前的版本，拒绝并发修改前的旧回填。 */
    private void fill(String prefix, List<FeedItem> fresh, Map<Long,String> versions, Function<FeedItem,Long> idOf) {
        try {
            byte[] script = bytes(WRITE.getScriptAsString());
            redis.executePipelined((RedisCallback<Object>) connection -> {
                for (FeedItem item : fresh) {
                    Long id = idOf.apply(item);
                    String key = prefix + id;
                    long ttl = ThreadLocalRandom.current().nextLong(1800000, 2100000);
                    try {
                        connection.scriptingCommands().eval(script, ReturnType.INTEGER, 2,
                                bytes(key), bytes(key + ":rev"), bytes(versions.get(id)),
                                JSON.writeValueAsBytes(item), bytes(Long.toString(ttl)));
                    } catch (JsonProcessingException error) {
                        log.warn("跳过无法序列化的 Feed 缓存 key={}", key);
                    }
                }
                return null;
            });
        } catch (DataAccessException error) {
            log.warn("Feed 缓存写入失败，本次使用数据库结果", error);
        }
    }

    private byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    public void eventChanged(long id) { invalidateAfterCommit(DETAIL + id); }
    public void organizerChanged(long id) { invalidateAfterCommit(BRIEF + id); }

    private void invalidateAfterCommit(String key) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() {
                try {
                    redis.execute(EVICT, List.of(key, key + ":rev"));
                } catch (DataAccessException error) {
                    log.warn("Feed 失效失败，等待 TTL key={}", key, error);
                }
            }
        });
    }
}
