package com.fuchang.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fuchang.common.BusinessException;
import com.fuchang.entity.Follow;
import com.fuchang.entity.User;
import com.fuchang.mapper.FollowMapper;
import com.fuchang.mapper.UserMapper;
import com.fuchang.service.IFollowService;
import com.fuchang.service.IFeedReadService;
import com.fuchang.service.IUserService;
import com.fuchang.vo.*;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Slf4j
@Service
@RequiredArgsConstructor
public class FollowServiceImpl extends ServiceImpl<FollowMapper, Follow> implements IFollowService {
    private static final int LIMIT = 1000;
    private static final String READY = "_ready";
    private static final DefaultRedisScript<Long> BUILD = new DefaultRedisScript<>();
    static {
        BUILD.setLocation(new ClassPathResource("lua/follow-cache.lua"));
        BUILD.setResultType(Long.class);
    }

    private final IUserService users;
    private final IFeedReadService reads;
    private final UserMapper accounts;
    private final StringRedisTemplate redis;

    private User check(User user, String role) {
        if (user == null || !role.equals(user.getRole()))
            throw new BusinessException(404, "用户不存在或账号类型不匹配");
        return user;
    }

    private boolean follows(long viewer, long organizer) {
        return lambdaQuery().eq(Follow::getUserId, viewer).eq(Follow::getOrganizerId, organizer).exists();
    }

    /** 锁当前用户，串行处理同一账号的多设备操作。重复请求不改变版本。 */
    @Override
    @Transactional
    public void change(long viewer, long organizer, boolean enabled) {
        User me = check(accounts.lock(viewer), "USER");
        check(users.getById(organizer), "ORGANIZER");
        if (follows(viewer, organizer) == enabled) return;
        String oldKey = key(me);
        if (enabled) {
            if (lambdaQuery().eq(Follow::getUserId, viewer).count() >= LIMIT)
                throw new BusinessException(409, "最多关注 1000 个主办方");
            Follow row = new Follow();
            row.setUserId(viewer);
            row.setOrganizerId(organizer);
            row.setCreatedAt(LocalDateTime.now());
            save(row);
        } else {
            lambdaUpdate().eq(Follow::getUserId, viewer).eq(Follow::getOrganizerId, organizer).remove();
        }
        // 关系与版本一起提交。旧版本即使删除失败也不会被新请求选中。
        boolean updated = users.lambdaUpdate().eq(User::getId, viewer)
                .setSql("follow_version = follow_version + 1").update();
        if (!updated) throw new IllegalStateException("关注版本更新失败");
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                if (!enabled) reads.invalidate(viewer);
                try {
                    redis.delete(oldKey);
                } catch (DataAccessException e) {
                    log.warn("旧关注集合等待 TTL 清理，key={}", oldKey, e);
                }
            }
        });
    }

    /** 数量和权限均以数据库为准，不能用可能已经过期的集合授权。 */
    @Override
    public FollowStatus status(long viewer, long organizer) {
        check(users.getById(organizer), "ORGANIZER");
        return new FollowStatus(follows(viewer, organizer),
                lambdaQuery().eq(Follow::getOrganizerId, organizer).count());
    }

    private List<Long> ids(long viewer) {
        return lambdaQuery().select(Follow::getOrganizerId).eq(Follow::getUserId, viewer)
                .orderByDesc(Follow::getId).list().stream().map(Follow::getOrganizerId).toList();
    }

    @Override
    public List<FollowCard> mine(long viewer) {
        return cards(ids(viewer));
    }

    /** 仅本人或粉丝可以浏览，按用户 ID 倒序翻页，避免大偏移量。 */
    @Override
    public List<FollowCard> fans(long viewer, long organizer, long before) {
        check(users.getById(organizer), "ORGANIZER");
        if (viewer != organizer && !follows(viewer, organizer))
            throw new BusinessException(403, "关注后才能查看其他粉丝");
        var page = lambdaQuery().select(Follow::getUserId).eq(Follow::getOrganizerId, organizer)
                .lt(before > 0, Follow::getUserId, before).orderByDesc(Follow::getUserId)
                .last("LIMIT 20").list();
        return cards(page.stream().map(Follow::getUserId).toList());
    }

    /** 同一数据库快照读版本和关系，防止用新版本号缓存旧关系。 */
    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<FollowCard> common(long viewer, long other) {
        if (viewer == other) throw new BusinessException(400, "请选择其他普通用户");
        User me = check(users.getById(viewer), "USER");
        User peer = check(users.getById(other), "USER");
        return cards(intersection(me, peer).stream().sorted().toList());
    }

    /** 两边都有标记才算有效交集。检查后恰好过期时不能误报零个共同关注。 */
    private Set<Long> intersection(User me, User peer) {
        try {
            ensureCached(me);
            ensureCached(peer);
            var members = redis.opsForSet().intersect(key(me), key(peer));
            if (members != null && members.contains(READY)) {
                return members.stream().filter(value -> !READY.equals(value))
                        .map(Long::valueOf).collect(Collectors.toSet());
            }
        } catch (DataAccessException e) {
            log.warn("关注缓存不可用，回源计算共同关注", e);
        }
        Set<Long> result = new HashSet<>(ids(me.getId()));
        result.retainAll(ids(peer.getId()));
        return result;
    }

    private String key(User user) {
        return "fc:follow:user:" + user.getId() + ":v" + user.getFollowVersion();
    }

    /** 空集合也放标记，避免没有关注的用户每次都触发重建。 */
    private void ensureCached(User user) {
        String key = key(user);
        if (Boolean.TRUE.equals(redis.opsForSet().isMember(key, READY))) return;
        List<String> members = new ArrayList<>();
        members.add(READY);
        for (Long id : ids(user.getId())) members.add(id.toString());
        redis.execute(BUILD, List.of(key), members.toArray());
    }

    /** 一次 IN 查询批量取公开资料，再恢复原顺序。 */
    private List<FollowCard> cards(List<Long> ids) {
        if (ids.isEmpty()) return List.of();
        var byId = users.lambdaQuery().select(User::getId, User::getNickname, User::getAvatar, User::getRole)
                .in(User::getId, ids).list().stream().collect(Collectors.toMap(User::getId, Function.identity()));
        return ids.stream().map(byId::get).filter(Objects::nonNull)
                .map(u -> new FollowCard(u.getId(), u.getNickname(), u.getAvatar(), u.getRole())).toList();
    }
}
