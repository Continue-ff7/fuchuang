package com.fuchang.config;

import org.springframework.amqp.core.*;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class FeedRabbitConfig {
    public static final String EXCHANGE = "fc.feed.direct";
    public static final String ROUTE = "feed.push";
    public static final String QUEUE = "fc.feed.push.v1";

    /** 消费失败进入独立死信队列，补发以数据库任务为准，避免立即循环重投。 */
    @Bean
    public Declarables feedTopology() {
        DirectExchange exchange = new DirectExchange(EXCHANGE, true, false);
        Queue dead = QueueBuilder.durable(QUEUE + ".dead").build();
        Queue queue = QueueBuilder.durable(QUEUE)
                .deadLetterExchange("").deadLetterRoutingKey(dead.getName()).build();
        return new Declarables(exchange, queue, dead, BindingBuilder.bind(queue).to(exchange).with(ROUTE));
    }
}
