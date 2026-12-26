package com.fuchang.config;

import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.amqp.core.*;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class EarlyRabbitConfig {
    public static final String QUEUE = "fc.early.order.v1";
    public static final String EXCHANGE = "fc.early.direct";
    public static final String ROUTE = "order.create";

    public static final String CLOSE = "fc.order.close.v1";

    @Value("${app.order-timeout-minutes}")
    private int minutes;

    /** 等待队列名带支付时限，避免修改 TTL 后与旧队列声明冲突。 */
    public String delayQueue() {
        return "fc.order.wait." + minutes + "m";
    }

    /** 线程池满时拒绝提交，申请表补投、订单扫描关单。 */
    @Bean
    public ThreadPoolTaskExecutor mqExecutor() {
        var pool = new ThreadPoolTaskExecutor();
        pool.setCorePoolSize(2);
        pool.setMaxPoolSize(4);
        pool.setQueueCapacity(256);
        pool.setThreadNamePrefix("mq-send-");
        return pool;
    }

    /** 声明建单、等待、关单和失败死信队列。 */
    @Bean
    public Declarables earlyTopology() {
        DirectExchange exchange = new DirectExchange(EXCHANGE, true, false);
        Queue dead = QueueBuilder.durable(QUEUE + ".dead").build();
        Queue orders = QueueBuilder.durable(QUEUE)
                .deadLetterExchange("").deadLetterRoutingKey(dead.getName()).build();
        // 等待队列没有消费者，到期通过默认交换机路由到关单队列。
        Queue wait = QueueBuilder.durable(delayQueue()).ttl(Math.multiplyExact(minutes, 60000))
                .deadLetterExchange("").deadLetterRoutingKey(CLOSE).build();
        Queue close = QueueBuilder.durable(CLOSE).deadLetterExchange("")
                .deadLetterRoutingKey(dead.getName()).build();
        return new Declarables(wait, close, exchange, orders, dead, BindingBuilder.bind(orders).to(exchange).with(ROUTE));
    }
}
