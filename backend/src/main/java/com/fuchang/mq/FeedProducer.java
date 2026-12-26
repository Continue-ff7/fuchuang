package com.fuchang.mq;

import com.fuchang.config.FeedRabbitConfig;
import com.fuchang.event.FeedPublished;
import com.fuchang.service.IFeedPushService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@RequiredArgsConstructor
public class FeedProducer {
    private final IFeedPushService tasks;
    private final ReliablePublisher sender;

    /** 默认 AFTER_COMMIT。只提交发送工作，HTTP 线程不等待粉丝分发。 */
    @TransactionalEventListener
    public void published(FeedPublished event) {
        sender.submit(Long.toString(event.feedId()), () -> send(event.feedId()));
    }

    /** 首发、补发都先抢同一个发送时间窗，消息体只带任务编号。 */
    public void send(long id) {
        if (tasks.claimSend(id)) {
            sender.publish(FeedRabbitConfig.EXCHANGE, FeedRabbitConfig.ROUTE, Long.toString(id));
        }
    }
}
