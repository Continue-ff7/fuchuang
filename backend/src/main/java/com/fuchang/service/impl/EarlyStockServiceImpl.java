package com.fuchang.service.impl;

import com.fuchang.service.IEarlyRequestService;
import com.fuchang.service.ITicketTypeService;
import com.fuchang.common.BusinessException;
import org.springframework.beans.factory.annotation.Value;
import com.fuchang.entity.*;
import com.fuchang.mapper.EventMapper;
import com.fuchang.mapper.QualificationMapper;
import com.fuchang.service.IEarlyStockService;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
@RequiredArgsConstructor
@Slf4j
public class EarlyStockServiceImpl implements IEarlyStockService {
    private final StringRedisTemplate redis;
    private final ITicketTypeService tickets;
    private final EventMapper events;
    private final IEarlyRequestService requests;
    private final QualificationMapper qualifications;
    @Value("${app.seckill.stock-prefix:fc:seckill:stock:}")
    private String prefix;
    @Value("${app.order-timeout-minutes}")
    private int timeoutMinutes;
    private final Clock clock;
    private static final DefaultRedisScript<Long> RESERVE = script("early-reserve.lua");
    private static final DefaultRedisScript<Long> RELEASE = script("early-refund.lua");

    /** 从类路径加载 Lua 脚本，按 Long 读取返回码。 */
    private static DefaultRedisScript<Long> script(String file) {
        DefaultRedisScript<Long> result = new DefaultRedisScript<>();
        result.setLocation(new ClassPathResource("lua/" + file));
        result.setResultType(Long.class);
        return result;
    }

    /** 按票种隔离库存和用户占位，避免与详情缓存共用键。 */
    private String key(long ticket) {
        return prefix + "{" + ticket + "}";
    }

    /** 按应用时区将售票时间转换成 Lua 比较用的毫秒值。 */
    private long millis(LocalDateTime time) {
        return time.atZone(clock.getZone()).toInstant().toEpochMilli();
    }

    /** 启动、发布或 Redis 丢失时加载。与受理和建单共用活动锁，防止重复初始化。 */
    @Transactional(isolation = Isolation.READ_COMMITTED, propagation = Propagation.REQUIRES_NEW)
    @Override
    public void warm(long ticket) {
        if (Boolean.TRUE.equals(redis.hasKey(key(ticket)))) return;
        TicketType type = tickets.getById(ticket);
        if (type == null || !type.isEarlyBird()) throw new BusinessException(400, "请选择早鸟票");
        Event event = events.selectForUpdate(type.getEventId());
        if (!"PUBLISHED".equals(event.getStatus())) throw new BusinessException(409, "活动未发布");
        if (Boolean.TRUE.equals(redis.hasKey(key(ticket)))) return;
        type = tickets.lockTicket(ticket);
        int available = type.getAvailableStock();
        Map<String,String> fields = new HashMap<>();
        fields.put("start", Long.toString(millis(type.opens(event))));
        fields.put("end", Long.toString(millis(type.closes(event))));
        // DONE 已扣数据库库存，只额外减去排队申请。
        for (EarlyRequest row : qualifications.active(ticket)) {
            fields.put("u:" + row.getUserId(), "early_" + row.getId());
            if ("PENDING".equals(row.getState())) available--;
        }
        fields.put("stock", Integer.toString(Math.max(0, available)));
        long ttl = Math.max(60, Duration.between(LocalDateTime.now(clock),
                type.closes(event).plusMinutes(timeoutMinutes + 60L)).getSeconds());
        // 活动排他锁保护快照；完整 Hash 连同过期时间一次发布。
        List<String> args = new ArrayList<>();
        args.add(Long.toString(ttl));
        fields.forEach((field, value) -> {
            args.add(field);
            args.add(value);
        });
        redis.execute(WARM, List.of(key(ticket)), args.toArray());
    }

    private static final DefaultRedisScript<Long> WARM = script("early-warm.lua");

    /** 预扣与记录待核对编号同一脚本执行，防止数据库受理前宕机。 */
    @Override
    public long reserve(long ticket, long user, String id) {
        return redis.execute(RESERVE, List.of(key(ticket), prefix + "unconfirmed"), "u:" + user, "early_" + id,
                Long.toString(clock.millis()), ticket + ":" + user + ":" + id);
    }

    /** 取出预扣超过一分钟仍未确认的记录，交由事务核对。 */
    @Override
    public Set<String> unconfirmed() {
        return redis.opsForZSet().rangeByScore(prefix + "unconfirmed", 0, clock.millis() - 60000, 0, 100);
    }

    /** 移除已核对的预扣记录，不影响用户的购买资格。 */
    @Override
    public void confirmed(String member) {
        redis.opsForZSet().remove(prefix + "unconfirmed", member);
    }

    /** 受理前复核 Redis 占位，防止库存重建后使用失效申请。 */
    @Override
    public String holder(long ticket, long user) {
        return (String) redis.opsForHash().get(key(ticket), "u:" + user);
    }

    /** 按原申请号释放，重复补偿不能误删新资格。 */
    @Override
    public void release(long ticket, long user, String token) {
        redis.execute(RELEASE, List.of(key(ticket)), "u:" + user, token);
    }

    /** 仅在数据库确认关闭或终止后归还。失败时持久补偿任务兜底。 */
    @Override
    public void releaseAfterCommit(long ticket, long user, String token) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    release(ticket, user, token);
                } catch (RuntimeException error) {
                    log.warn("早鸟库存释放等待重试 ticket={}", ticket, error);
                }
            }
        });
    }

    /** 持久补偿任务。即使提交后 JVM 退出，下一轮也能安全重试。 */
    @Override
    public void retryRelease(EarlyRequest row) {
        redis.execute(RELEASE, List.of(key(row.getTicketTypeId())), "u:" + row.getUserId(), "early_" + row.getId());
        requests.released(row.getId());
    }

    /** 售票窗口改变后删除旧快照，随后从数据库重建。 */
    @Override
    public void invalidate(long ticket) {
        redis.delete(key(ticket));
    }
}
