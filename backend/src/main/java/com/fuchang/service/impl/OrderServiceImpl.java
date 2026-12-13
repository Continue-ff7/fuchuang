package com.fuchang.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fuchang.common.BusinessException;
import com.fuchang.dto.BookingDTO;
import com.fuchang.entity.Event;
import com.fuchang.entity.Order;
import com.fuchang.entity.StockLog;
import com.fuchang.entity.Ticket;
import com.fuchang.entity.TicketType;
import com.fuchang.mapper.EventMapper;
import com.fuchang.mapper.OrderMapper;
import com.fuchang.mapper.StockLogMapper;
import com.fuchang.mapper.TicketMapper;
import com.fuchang.mapper.TicketTypeMapper;
import com.fuchang.service.IOrderService;
import com.fuchang.service.IUserService;
import com.fuchang.vo.CheckInVO;
import com.fuchang.vo.OrderVO;
import com.fuchang.vo.TicketCheckVO;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderServiceImpl extends ServiceImpl<OrderMapper, Order> implements IOrderService {
    private final EventMapper eventMapper;
    private final TicketTypeMapper ticketTypeMapper;
    private final TicketMapper ticketMapper;
    private final StockLogMapper stockLogMapper;
    private final Clock clock;
    private final int timeoutMinutes;
    private final IUserService userService;

    public OrderServiceImpl(EventMapper eventMapper, TicketTypeMapper ticketTypeMapper,
                            TicketMapper ticketMapper, StockLogMapper stockLogMapper, Clock clock,
                            @Value("${app.order-timeout-minutes}") int timeoutMinutes,
                            IUserService userService) {
        if (timeoutMinutes < 1) {
            throw new IllegalArgumentException("Order timeout must be positive");
        }
        this.eventMapper = eventMapper;
        this.ticketTypeMapper = ticketTypeMapper;
        this.ticketMapper = ticketMapper;
        this.stockLogMapper = stockLogMapper;
        this.clock = clock;
        this.timeoutMinutes = timeoutMinutes;
        this.userService = userService;
    }

    /**
     * 同步购票：活动行锁协调限购校验，请求编号保证幂等，事务内预占库存并建单。
     * 目前使用 MySQL 防超卖，尚未引入 Redis 秒杀与 MQ 异步下单。
     */
    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public OrderVO book(long userId, BookingDTO request) {
        userService.requireRole(userId, "USER");
        TicketType type = ticketTypeMapper.selectById(request.ticketTypeId());
        if (type == null) {
            throw new BusinessException(404, "票种不存在");
        }
        // 同一活动的预占串行校验，READ_COMMITTED 确保等待锁后读取到最新的限购占用。
        Event event = eventMapper.selectForUpdate(type.getEventId());
        Order existing = baseMapper.selectByRequest(userId, request.requestKey());
        if (existing != null) {
            if (existing.getTicketTypeId() != request.ticketTypeId()
                    || existing.getQuantity() != request.quantity()) {
                throw new BusinessException(409, "请求编号已用于另一笔购买，请刷新后重试");
            }
            return detail(userId, existing.getId());
        }
        LocalDateTime now = LocalDateTime.now(clock);
        if (!"PUBLISHED".equals(event.getStatus()) || now.isBefore(event.getSaleStartsAt())
                || !now.isBefore(event.getSaleEndsAt())) {
            throw new BusinessException(409, "当前不在售票时间内");
        }
        int occupied = baseMapper.countOccupied(userId, request.ticketTypeId());
        if (occupied + request.quantity() > type.getPerUserLimit()) {
            throw new BusinessException(409, "超过该票种的每人购买上限");
        }
        if (ticketTypeMapper.reserve(request.ticketTypeId(), request.quantity()) == 0) {
            throw new BusinessException(409, "余票不足");
        }
        Order order = new Order();
        order.setId(UUID.randomUUID().toString());
        order.setRequestKey(request.requestKey());
        order.setUserId(userId);
        order.setEventId(event.getId());
        order.setTicketTypeId(type.getId());
        order.setEventTitle(event.getTitle());
        order.setTicketName(type.getName());
        order.setVenue(event.getVenue());
        order.setStartsAt(event.getStartsAt());
        order.setQuantity(request.quantity());
        order.setAmountCents(Math.multiplyExact(type.getPriceCents(), request.quantity()));
        order.setStatus("PENDING");
        order.setExpiresAt(now.plusMinutes(timeoutMinutes));
        order.setCreatedAt(now);
        save(order);
        logStock(order, "RESERVE");
        return detail(userId, order.getId());
    }

    /** 校验普通用户角色，查询其最近的订单。 */
    @Override
    public List<OrderVO> mine(long userId) {
        userService.requireRole(userId, "USER");
        return baseMapper.selectByUser(userId);
    }

    /** 只读取属于当前用户的订单，并补充该订单的电子票。 */
    @Override
    public OrderVO detail(long userId, String id) {
        userService.requireRole(userId, "USER");
        OrderVO order = baseMapper.selectOwned(id, userId);
        if (order == null) {
            throw new BusinessException(404, "订单不存在");
        }
        order.setTickets(ticketMapper.selectByOrder(id));
        return order;
    }

    /**
     * 模拟支付：锁定订单，已支付则直接返回；未超时才确认并生成电子票。
     * 超时订单走关单释放库存流程，与取消和定时关单通过行锁协调。
     */
    @Override
    @Transactional
    public OrderVO pay(long userId, String id) {
        userService.requireRole(userId, "USER");
        Order order = lockedOrder(id, userId);
        if ("PAID".equals(order.getStatus())) {
            return detail(userId, id);
        }
        if (!"PENDING".equals(order.getStatus())) {
            throw new BusinessException(409, "订单已关闭");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        if (!now.isBefore(order.getExpiresAt())) {
            closeLocked(order);
            OrderVO result = detail(userId, id);
            result.setMessage("订单已超时，库存已释放");
            return result;
        }
        baseMapper.markPaid(id, now);
        for (int i = 0; i < order.getQuantity(); i++) {
            Ticket ticket = new Ticket();
            ticket.setId(UUID.randomUUID().toString());
            ticket.setOrderId(id);
            ticket.setCode(UUID.randomUUID().toString().replace("-", ""));
            ticket.setStatus("VALID");
            ticketMapper.insert(ticket);
        }
        logStock(order, "CONFIRM");
        return detail(userId, id);
    }

    /** 锁定并取消当前用户的待支付订单；重复取消不重复释放库存。 */
    @Override
    @Transactional
    public void cancel(long userId, String id) {
        userService.requireRole(userId, "USER");
        Order order = lockedOrder(id, userId);
        if ("CLOSED".equals(order.getStatus())) {
            return;
        }
        if (!"PENDING".equals(order.getStatus())) {
            throw new BusinessException(409, "已支付订单无法直接取消");
        }
        closeLocked(order);
    }

    /** 分页挑选已过期的待支付订单 ID，供定时任务逐笔处理。 */
    @Override
    public List<String> listExpiredIds(LocalDateTime now, int limit) {
        return baseMapper.selectExpiredIds(now, limit);
    }

    /** 事务内锁定并重新检查订单，仍为超时待支付状态时才关单。 */
    @Override
    @Transactional
    public void closeExpired(String id) {
        Order order = baseMapper.selectForUpdate(id);
        if (order != null && "PENDING".equals(order.getStatus())
                && !LocalDateTime.now(clock).isBefore(order.getExpiresAt())) {
            closeLocked(order);
        }
    }

    /** 锁定订单并检查归属；调用方必须处在事务中才能持续持有行锁。 */
    private Order lockedOrder(String id, long userId) {
        Order order = baseMapper.selectForUpdate(id);
        if (order == null || order.getUserId() != userId) {
            throw new BusinessException(404, "订单不存在");
        }
        return order;
    }

    /**
     * 关闭已锁定的待支付订单、恢复票种库存并写释放流水。
     * 由事务方法调用，状态条件更新避免重复释放。
     */
    private void closeLocked(Order order) {
        if (baseMapper.markClosed(order.getId(), LocalDateTime.now(clock)) == 0) {
            return;
        }
        if (ticketTypeMapper.release(order.getTicketTypeId(), order.getQuantity()) != 1) {
            throw new IllegalStateException("库存释放与订单预占记录不一致");
        }
        logStock(order, "RELEASE");
    }

    /** 记录订单的库存预占、确认或释放流水，随调用方事务一起提交。 */
    private void logStock(Order order, String action) {
        StockLog log = new StockLog();
        log.setOrderId(order.getId());
        log.setTicketTypeId(order.getTicketTypeId());
        log.setAction(action);
        log.setQuantity(order.getQuantity());
        log.setCreatedAt(LocalDateTime.now(clock));
        stockLogMapper.insert(log);
    }

    /** 锁定票券并校验主办方与核销时间；重复核销返回原已核销状态。 */
    @Override
    @Transactional
    public CheckInVO checkIn(long organizerId, String code) {
        userService.requireRole(organizerId, "ORGANIZER");
        TicketCheckVO ticket = ticketMapper.selectForCheckIn(code);
        if (ticket == null || ticket.getOrganizerId() != organizerId) {
            throw new BusinessException(404, "票券不存在或不属于你的活动");
        }
        if ("USED".equals(ticket.getStatus())) {
            return new CheckInVO("此票已核销", true, ticket.getEventTitle(), ticket.getTicketName());
        }
        if (!"VALID".equals(ticket.getStatus())) {
            throw new BusinessException(409, "当前票券不可核销");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        if (now.isBefore(ticket.getStartsAt().minusHours(2)) || !now.isBefore(ticket.getEndsAt())) {
            throw new BusinessException(409, "可在活动开始前两小时至结束前核销");
        }
        ticketMapper.markUsed(ticket.getId(), organizerId, now);
        return new CheckInVO("核销成功", false, ticket.getEventTitle(), ticket.getTicketName());
    }

    /** 校验主办方角色，只返回其活动对应的订单。 */
    @Override
    public List<OrderVO> organizerOrders(long organizerId) {
        userService.requireRole(organizerId, "ORGANIZER");
        return baseMapper.selectByOrganizer(organizerId);
    }
}
