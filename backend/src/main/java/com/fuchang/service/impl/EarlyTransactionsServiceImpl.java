package com.fuchang.service.impl;

import com.fuchang.service.IEarlyStockService;
import com.fuchang.service.IEarlyRequestService;
import com.fuchang.service.ITicketTypeService;
import com.fuchang.common.BusinessException;
import com.fuchang.event.ReservationAccepted;
import org.springframework.context.ApplicationEventPublisher;
import com.fuchang.dto.BookingDTO;
import com.fuchang.entity.*;
import com.fuchang.mapper.EventMapper;
import com.fuchang.mapper.QualificationMapper;
import com.fuchang.service.IEarlyTransactionsService;
import com.fuchang.service.IOrderService;
import com.fuchang.vo.EarlyResult;
import java.time.Clock;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 单独的 Bean 保证事务经 Spring 代理调用。网络投递不占用数据库行锁。 */
@Service
@RequiredArgsConstructor
public class EarlyTransactionsServiceImpl implements IEarlyTransactionsService {
    private final IEarlyRequestService requests;
    private final QualificationMapper qualifications;
    private final ApplicationEventPublisher publisher;
    private final EventMapper events;
    private final ITicketTypeService tickets;
    private final IEarlyStockService stock;
    private final IOrderService orderService;
    private final Clock clock;

    /** 只持久化已通过 Lua 的申请。此记录同时是待发送任务。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    @Override
    public EarlyResult accept(long user, long ticket, String id) {
        TicketType type = tickets.getById(ticket);
        if (type == null || !type.isEarlyBird()) throw new BusinessException(409, "票种无效");
        Event event = events.selectForShare(type.getEventId());
        // 等待活动编辑完成后重新读取可能已变更的独立窗口。
        type = tickets.getById(ticket);
        EarlyRequest existing = requests.getById(id);
        if (existing != null) return EarlyResult.from(existing);
        if (!("early_" + id).equals(stock.holder(ticket, user))) {
            throw new BusinessException(409, "库存已刷新，请重新提交");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        if (!"PUBLISHED".equals(event.getStatus()) || now.isBefore(type.opens(event))
                || !now.isBefore(type.closes(event))) throw new BusinessException(409, "当前不在售票时间");
        EarlyRequest row = new EarlyRequest();
        row.setId(id);
        row.setUserId(user);
        row.setTicketTypeId(ticket);
        row.setState("PENDING");
        row.setCreatedAt(now);
        // 首发不等扫描。首次发送前进程退出时，15 秒后由重投任务接管。
        row.setNextSend(now.plusSeconds(15));
        requests.save(row);
        qualifications.acquire(row);
        publisher.publishEvent(new ReservationAccepted(id));
        return EarlyResult.from(row);
    }

    /** 请求提交结果不明时，重新锁定活动并查主库，禁止误退已经提交的申请。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    @Override
    public void repair(long ticket, long user, String id) {
        events.selectForUpdate(tickets.getById(ticket).getEventId());
        EarlyRequest row = requests.getById(id);
        if (row == null || "FAILED".equals(row.getState()) || "CLOSED".equals(row.getState())) {
            stock.release(ticket, user, "early_" + id);
        }
    }

    /** 订单、库存流水和申请成功标记同事务提交，重投只读终态。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    @Override
    public void consume(String id) {
        EarlyRequest row = requests.lock(id);
        if (row == null || !"PENDING".equals(row.getState())) return;
        if (!row.getCreatedAt().plusMinutes(5).isAfter(LocalDateTime.now(clock))) {
            throw new BusinessException(409, "排队超时，已释放名额");
        }
        BookingDTO input = new BookingDTO(row.getTicketTypeId(), 1, "early_" + id);
        String order = orderService.bookReserved(row.getUserId(), input, row.getCreatedAt()).getId();
        if (!requests.done(id, order)) throw new IllegalStateException("抢购申请状态冲突");
    }

    /** 与消费者竞争同一行。已成功的申请不能被超时任务回补。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    @Override
    public void fail(String id, String reason) {
        EarlyRequest row = requests.lock(id);
        if (row == null || !"PENDING".equals(row.getState())) return;
        events.selectForShare(tickets.getById(row.getTicketTypeId()).getEventId());
        if (requests.fail(id, reason)) {
            qualifications.release(row.getTicketTypeId(), row.getUserId(), id);
            stock.releaseAfterCommit(row.getTicketTypeId(), row.getUserId(), "early_" + id);
        }
    }
}
