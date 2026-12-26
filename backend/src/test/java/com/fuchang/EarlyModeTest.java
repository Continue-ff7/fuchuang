package com.fuchang;

import com.fuchang.config.EarlyRabbitConfig;
import com.fuchang.task.EarlyRecoveryTask;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.rabbit.listener.RabbitListenerEndpointRegistry;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
    "spring.rabbitmq.listener.simple.auto-startup=false",
    "spring.rabbitmq.dynamic=false",
    "spring.datasource.url=jdbc:h2:mem:early_boot;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1"
})
@ActiveProfiles("test")
class EarlyModeTest {
    @Autowired EarlyRecoveryTask dispatcher;
    @Autowired EarlyRabbitConfig config;
    @Autowired RabbitListenerEndpointRegistry listeners;
    @Autowired @Qualifier("earlyTopology") Declarables topology;
    @Autowired @Qualifier("feedTopology") Declarables feedTopology;

    @Test
    void asyncModeRegistersListenerWithoutConnectingToBroker() {
        assertNotNull(dispatcher);
        assertEquals(6, topology.getDeclarables().size());
        assertEquals(4, feedTopology.getDeclarables().size());
        assertEquals(3, listeners.getListenerContainers().size());
        listeners.getListenerContainers().forEach(container -> assertFalse(container.isRunning()));
    }
}
