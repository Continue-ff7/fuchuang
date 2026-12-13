package com.fuchang.task;

import com.fuchang.service.IOrderService;
import java.time.Clock;
import java.time.LocalDateTime;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class OrderExpiryTask {
    private static final Logger LOG = LoggerFactory.getLogger(OrderExpiryTask.class);
    private final IOrderService orderService;
    private final Clock clock;

    public OrderExpiryTask(IOrderService orderService, Clock clock) {
        this.orderService = orderService;
        this.clock = clock;
    }

    /**
     * 按配置间隔扫描最多 100 笔过期订单，逐笔调用事务关单方法。
     * 单笔失败记录日志，避免中断本批其他订单处理。
     */
    @Scheduled(fixedDelayString = "${app.close-scan-ms}", initialDelayString = "${app.close-scan-ms}")
    public void closeExpired() {
        for (String id : orderService.listExpiredIds(LocalDateTime.now(clock), 100)) {
            try {
                orderService.closeExpired(id);
            } catch (Exception error) {
                LOG.error("Failed to close order {}", id, error);
            }
        }
    }
}
