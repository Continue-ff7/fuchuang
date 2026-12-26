package com.fuchang.mq;

import com.fuchang.config.FeedRabbitConfig;
import com.fuchang.service.IFeedPushService;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class FeedConsumer {
    private final IFeedPushService tasks;

    /** 成功或重复消息正常返回后由容器 ACK；异常向外抛出进入死信队列。 */
    @RabbitListener(queues = FeedRabbitConfig.QUEUE)
    public void receive(String id) {
        tasks.consume(Long.parseLong(id));
    }
}
