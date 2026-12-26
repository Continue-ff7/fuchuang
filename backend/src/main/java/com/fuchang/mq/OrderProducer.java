package com.fuchang.mq;

import com.fuchang.config.EarlyRabbitConfig;
import com.fuchang.service.IEarlyRequestService;
import java.time.Clock;
import java.time.LocalDateTime;
import org.springframework.transaction.event.TransactionalEventListener;
import com.fuchang.event.ReservationAccepted;
import com.fuchang.event.OrderCreated;

import org.springframework.stereotype.Component;
import lombok.RequiredArgsConstructor;


@Component
@RequiredArgsConstructor
public class OrderProducer {
    private final IEarlyRequestService requests;
    private final ReliablePublisher sender;
    private final Clock clock;
    private final EarlyRabbitConfig config;

    /** 提交之后才能发消息，否则消费者可能读不到申请。 */
    @TransactionalEventListener
    public void accepted(ReservationAccepted event) {
        sender.submit(event.getRequestId(), () -> send(event.getRequestId()));
    }

    /** 建单提交后投递订单号，等待队列到期后触发关单。 */
    @TransactionalEventListener
    public void created(OrderCreated event) {
        sender.submit(event.getOrderId(), () -> sender.publish("", config.delayQueue(), event.getOrderId()));
    }

    /** 首发和补发共用条件更新，避免两台实例同时领取同一次投递。 */
    public void send(String id) {
        LocalDateTime now = LocalDateTime.now(clock);
        if (requests.claim(id, now, now.plusSeconds(15)) == 1) {
            sender.publish(EarlyRabbitConfig.EXCHANGE, EarlyRabbitConfig.ROUTE, id);
        }
    }

}
