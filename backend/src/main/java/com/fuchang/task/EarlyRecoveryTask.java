package com.fuchang.task;

import com.fuchang.entity.EarlyRequest;
import com.fuchang.entity.TicketType;
import com.fuchang.service.IEarlyRequestService;
import com.fuchang.service.ITicketTypeService;
import com.fuchang.event.EarlyScheduleChanged;
import com.fuchang.event.EventVisibilityChanged;
import com.fuchang.service.IEarlyStockService;
import com.fuchang.service.IEarlyTransactionsService;
import java.time.Clock;
import java.time.LocalDateTime;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.event.TransactionalEventListener;
import com.fuchang.mq.OrderProducer;

import org.springframework.stereotype.Component;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Component
@RequiredArgsConstructor
@Slf4j
public class EarlyRecoveryTask {
    private final IEarlyRequestService requests;
    private final ITicketTypeService tickets;
    private final IEarlyTransactionsService transactions;
    private final IEarlyStockService stock;
    private final OrderProducer producer;
    private final Clock clock;

    /** 加载有效票种缺失的库存快照，已有预扣不能被覆盖。 */
    @Scheduled(fixedDelayString = "${app.warm-scan-ms:60000}", initialDelayString = "${app.warm-scan-ms:60000}")
    @EventListener(ApplicationReadyEvent.class)
    public void warm() {
        for (long ticket : requests.live(LocalDateTime.now(clock))) {
            try {
                stock.warm(ticket);
            } catch (RuntimeException error) {
                log.warn("预热失败，首次请求重试 ticket={}", ticket, error);
            }
        }
    }

    /** 活动时间修改提交后刷新对应秒杀库存窗口。 */
    @TransactionalEventListener
    public void changed(EarlyScheduleChanged event) {
        refreshStock(event.getEventId(), true);
    }

    /** 下架删除预扣快照，恢复时按数据库余量及已有资格重新预热。 */
    @TransactionalEventListener
    public void visibility(EventVisibilityChanged event) {
        refreshStock(event.eventId(), event.listed());
    }

    private void refreshStock(long eventId, boolean warm) {
        try {
            for (TicketType ticket : tickets.selectByEvent(eventId)) {
                if (!ticket.isEarlyBird()) continue;
                stock.invalidate(ticket.getId());
                if (warm) stock.warm(ticket.getId());
            }
        } catch (RuntimeException error) {
            log.warn("早鸟规则刷新失败，请检查 Redis 和售票时间", error);
        }
    }

    /** 单独扫描，不让 MQ 断线影响超时终止与库存补偿。 */
    @Scheduled(fixedDelayString = "${app.repair-scan-ms:5000}", initialDelayString = "${app.recovery-delay:5000}")
    public void recover() {
        for (String id : requests.expired(LocalDateTime.now(clock).minusMinutes(5))) {
            transactions.fail(id, "排队超时，已释放名额");
        }
        for (EarlyRequest row : requests.releases()) {
            try {
                stock.retryRelease(row);
            } catch (RuntimeException unavailable) {
                log.warn("库存补偿等待下一轮 id={}", row.getId(), unavailable);
                break;
            }
        }
        // Lua 预扣后若进程退出，核对数据库再决定是否归还。
        for (String member : stock.unconfirmed()) {
            String[] parts = member.split(":");
            transactions.repair(Long.parseLong(parts[0]), Long.parseLong(parts[1]), parts[2]);
            stock.confirmed(member);
        }
    }

    /** 申请即发送任务。预先推进下次投递时间，进程崩溃后可继续扫描。 */
    @Scheduled(fixedDelayString = "${app.retry-scan-ms:2000}", initialDelayString = "${app.recovery-delay:5000}")
    public void dispatch() {
        LocalDateTime now = LocalDateTime.now(clock);
        for (String id : requests.due(now)) {
            EarlyRequest row = requests.getById(id);
            if (row == null || !"PENDING".equals(row.getState())) continue;
            if (!row.getCreatedAt().plusMinutes(5).isAfter(now)) {
                transactions.fail(id, "排队超时，已释放名额");
                continue;
            }
            try {
                producer.send(id);
            } catch (RuntimeException error) {
                log.warn("补发失败 id={}", id, error);
                break;
            }
        }
    }
}
