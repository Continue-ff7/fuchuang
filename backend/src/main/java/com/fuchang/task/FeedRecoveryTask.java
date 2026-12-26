package com.fuchang.task;

import com.fuchang.mq.FeedProducer;
import com.fuchang.service.IFeedPushService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class FeedRecoveryTask {
    private final IFeedPushService tasks;
    private final FeedProducer producer;

    /** 只补投到期的未完成任务；不轮询用户收件箱，也不直接执行 Redis 分发。 */
    @Scheduled(fixedDelayString = "${app.feed-scan-ms:30000}", initialDelayString = "${app.recovery-delay:30000}")
    public void recover() {
        for (long id : tasks.due()) {
            try {
                producer.send(id);
            } catch (RuntimeException error) {
                log.warn("Feed 补投失败，等待下次扫描 feedId={}", id, error);
                break;
            }
        }
    }
}
