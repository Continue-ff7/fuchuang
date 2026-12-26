package com.fuchang.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fuchang.entity.Feed;
import com.fuchang.entity.FeedPushTask;
import com.fuchang.event.FeedPublished;
import com.fuchang.mapper.FeedMapper;
import com.fuchang.mapper.FeedPushTaskMapper;
import com.fuchang.service.FeedPipeline;
import com.fuchang.service.FeedStreams;
import com.fuchang.service.IFeedPushService;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class FeedPushServiceImpl extends ServiceImpl<FeedPushTaskMapper, FeedPushTask> implements IFeedPushService {
    private static final long TIMEOUT_MS = 60_000;
    private static final String PENDING = "PENDING";
    private static final String RUNNING = "RUNNING";
    private static final String DONE = "DONE";
    private final FeedMapper feeds;
    private final FeedPipeline pipeline;
    private final FeedStreams streams;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    @Value("${app.feed-batch-size:500}")
    private int batchSize;

    /** 和动态、收件记录同事务保存。即使提交后进程退出，扫描也能找到这条任务。 */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void create(long feedId, int total) {
        FeedPushTask task = new FeedPushTask();
        task.setFeedId(feedId);
        task.setState(PENDING);
        task.setTotal(total);
        task.setNextSend(clock.millis());
        save(task);
        events.publishEvent(new FeedPublished(feedId));
    }

    @Override
    public List<Long> due() {
        return lambdaQuery().select(FeedPushTask::getFeedId)
                .in(FeedPushTask::getState, PENDING, RUNNING)
                .le(FeedPushTask::getNextSend, clock.millis())
                .orderByAsc(FeedPushTask::getNextSend).last("LIMIT 50")
                .list().stream().map(FeedPushTask::getFeedId).toList();
    }

    /** 原子领取发送窗口。运行租约过期后撤销旧消费者的推进权限。 */
    @Override
    public boolean claimSend(long id) {
        long now = clock.millis();
        return lambdaUpdate().eq(FeedPushTask::getFeedId, id)
                .in(FeedPushTask::getState, PENDING, RUNNING)
                .le(FeedPushTask::getNextSend, now)
                .set(FeedPushTask::getState, PENDING)
                .set(FeedPushTask::getOwnerToken, null)
                .set(FeedPushTask::getNextSend, now + TIMEOUT_MS)
                .setSql("attempts = attempts + 1").update();
    }

    /** 每个 UPDATE 独立提交。禁止用一个大事务包住整个循环，否则中途失败会丢掉断点。 */
    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void consume(long id) {
        String token = UUID.randomUUID().toString();
        boolean claimed = lambdaUpdate().eq(FeedPushTask::getFeedId, id)
                .eq(FeedPushTask::getState, PENDING)
                .set(FeedPushTask::getState, RUNNING)
                .set(FeedPushTask::getOwnerToken, token)
                .set(FeedPushTask::getNextSend, clock.millis() + TIMEOUT_MS).update();
        if (!claimed) return;

        try {
            distribute(id, token);
        } catch (RuntimeException error) {
            // 仅释放自己的租约，不清空已完成批次。若数据库也故障，超时扫描仍可接管。
            lambdaUpdate().eq(FeedPushTask::getFeedId, id).eq(FeedPushTask::getOwnerToken, token)
                    .set(FeedPushTask::getState, PENDING).set(FeedPushTask::getOwnerToken, null)
                    .set(FeedPushTask::getNextSend, clock.millis() + TIMEOUT_MS)
                    .setSql("failures = failures + 1").update();
            throw error;
        }
    }

    /** 查下一批 → Pipeline 收齐回执 → 校验任务所有者和旧游标 → 提交新游标并续租。 */
    private void distribute(long id, String token) {
        FeedPushTask task = getById(id);
        if (!token.equals(task.getOwnerToken())) return;
        Feed feed = feeds.selectById(id);
        long after = task.getLastUserId();
        int delivered = task.getDelivered();
        int size = Math.min(1000, Math.max(1, batchSize));
        while (delivered < task.getTotal()) {
            List<Long> users = feeds.recipients(id, after, size);
            if (users.isEmpty()) throw new IllegalStateException("收件记录不完整，feedId=" + id);
            pipeline.write(feed, users);
            long last = users.get(users.size() - 1);
            delivered += users.size();
            boolean done = delivered == task.getTotal();
            boolean advanced = lambdaUpdate().eq(FeedPushTask::getFeedId, id)
                    .eq(FeedPushTask::getOwnerToken, token).eq(FeedPushTask::getLastUserId, after)
                    .set(FeedPushTask::getLastUserId, last).set(FeedPushTask::getDelivered, delivered)
                    .set(FeedPushTask::getState, done ? DONE : RUNNING)
                    .set(FeedPushTask::getOwnerToken, done ? null : token)
                    .set(FeedPushTask::getNextSend, done ? 0L : clock.millis() + TIMEOUT_MS).update();
            if (!advanced) return;
            // 先保存断点，再尽力通知在线用户，SSE 不参与 MQ 重试。
            for (long user : users) streams.changed(user, "feed");
            log.debug("Feed 批次提交 feedId={} lastUserId={} delivered={}/{}", id, last, delivered, task.getTotal());
            after = last;
        }
    }
}
