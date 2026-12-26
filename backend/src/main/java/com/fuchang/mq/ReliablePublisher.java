package com.fuchang.mq;

import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import java.util.UUID;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import java.util.concurrent.RejectedExecutionException;
import org.springframework.stereotype.Component;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Component
@RequiredArgsConstructor
@Slf4j
public class ReliablePublisher {
    private final RabbitTemplate rabbit;
    private final ThreadPoolTaskExecutor mqExecutor;

    /** 线程池拒绝或发送异常时保留申请，由业务定时任务补偿。 */
    public void submit(String id, Runnable job) {
        try {
            mqExecutor.execute(() -> {
                try {
                    job.run();
                } catch (RuntimeException error) {
                    log.warn("发送失败，等待定时任务处理 id={}", id, error);
                }
            });
        } catch (RejectedExecutionException error) {
            log.warn("投递线程池满，等待定时任务处理 id={}", id);
        }
    }

    /** 设置持久化和业务编号，检查 Broker 确认及不可路由退回。 */
    public void publish(String exchange, String route, String id) {
        CorrelationData correlation = new CorrelationData(UUID.randomUUID().toString());
        correlation.getFuture().whenComplete((confirm, error) -> {
            if (error != null || !confirm.isAck() || correlation.getReturned() != null) {
                log.warn("消息未确认或未路由，等待定时任务处理 id={}", id);
            }
        });
        rabbit.convertAndSend(exchange, route, id, message -> {
            message.getMessageProperties().setDeliveryMode(MessageDeliveryMode.PERSISTENT);
            message.getMessageProperties().setMessageId(id);
            return message;
        }, correlation);
    }
}
