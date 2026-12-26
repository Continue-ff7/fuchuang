package com.fuchang.mq;

import com.fuchang.common.BusinessException;
import com.fuchang.config.EarlyRabbitConfig;
import com.fuchang.service.IEarlyTransactionsService;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import com.fuchang.service.IOrderService;

import org.springframework.stereotype.Component;
import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class OrderConsumer {
    private final IEarlyTransactionsService transactions;
    private final IOrderService orders;

    /** 到期消息可能重复，关单事务再次检查状态和截止时间。 */
    @RabbitListener(queues = EarlyRabbitConfig.CLOSE)
    public void close(String id) {
        orders.closeExpired(id);
    }

    /** AUTO 确认在监听方法正常返回后发生。非业务异常进入死信队列，由申请表重新投递。 */
    @RabbitListener(queues = EarlyRabbitConfig.QUEUE)
    public void receive(String id) {
        try {
            transactions.consume(id);
        } catch (BusinessException rejected) {
            if (rejected.status() >= 500) throw rejected;
            transactions.fail(id, rejected.getMessage());
        }
    }
}
