package com.fuchang.service.impl;

import com.fuchang.service.IEarlyStockService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fuchang.common.BusinessException;
import com.fuchang.dto.BookingDTO;
import com.fuchang.entity.Event;
import com.fuchang.entity.Order;
import com.fuchang.entity.StockLog;
import com.fuchang.entity.Ticket;
import com.fuchang.entity.TicketType;
import com.fuchang.mapper.EventMapper;
import com.fuchang.service.IEarlyRequestService;
import com.fuchang.mapper.QualificationMapper;
import com.fuchang.enums.SaleMode;
import com.fuchang.event.OrderCreated;
import org.springframework.context.ApplicationEventPublisher;
import com.fuchang.mapper.OrderMapper;
import com.fuchang.mapper.StockLogMapper;
import com.fuchang.service.ITicketService;
import com.fuchang.service.ITicketTypeService;
import com.fuchang.service.IOrderService;
import com.fuchang.service.IUserService;
import com.fuchang.vo.CheckInVO;
import com.fuchang.vo.OrderVO;
import com.fuchang.vo.TicketCheckVO;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderServiceImpl extends ServiceImpl<OrderMapper, Order> implements IOrderService {
    private final EventMapper eventMapper;
    private final ITicketTypeService ticketTypeService;
    private final ITicketService ticketService;
    private final StockLogMapper stockLogMapper;
    private final Clock clock;
    private final int timeoutMinutes;
    private final IUserService userService;
    private final QualificationMapper qualifications;
    private final ApplicationEventPublisher publisher;
    private final IEarlyStockService earlyStock;
    private final IEarlyRequestService earlyRequestService;


    public OrderServiceImpl(EventMapper eventMapper, ITicketTypeService ticketTypeService,
                            ITicketService ticketService, StockLogMapper stockLogMapper, Clock clock,
                            @Value("${app.order-timeout-minutes}") int timeoutMinutes,
                            IUserService userService, QualificationMapper qualifications,
                            ApplicationEventPublisher publisher, IEarlyStockService earlyStock, IEarlyRequestService earlyRequestService) {
        this.earlyStock = earlyStock;
        this.earlyRequestService = earlyRequestService;
        this.qualifications = qualifications;
        this.publisher = publisher;
        if (timeoutMinutes < 1) {
            throw new IllegalArgumentException("Order timeout must be positive");
        }
        this.eventMapper = eventMapper;
        this.ticketTypeService = ticketTypeService;
        this.ticketService = ticketService;
        this.stockLogMapper = stockLogMapper;
        this.clock = clock;
        this.timeoutMinutes = timeoutMinutes;
        this.userService = userService;
    }

    /** 普通票同步建单，内部请求号仅供消费者使用。 */
    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public OrderVO book(long userId, BookingDTO request) {
        if (request.requestKey().startsWith("early_")) throw new BusinessException(400, "保留请求编号");
        return place(userId, request, null);
    }

    /** 加入消费者事务，订单、流水和申请成功标志一起提交。 */
    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public OrderVO bookReserved(long userId, BookingDTO request, LocalDateTime acceptedAt) {
        return place(userId, request, acceptedAt);
    }

    /** 普通票按累计限购校验，秒杀票按受理时间校验，两者共用扣库存与建单。 */
    private OrderVO place(long userId, BookingDTO request, LocalDateTime acceptedAt) {
        userService.requireRole(userId, "USER");
        TicketType type = ticketTypeService.getById(request.ticketTypeId());
        if (type == null) {
            throw new BusinessException(404, "票种不存在");
        }
        if (acceptedAt != null && (!type.isEarlyBird() || request.quantity() != 1)) {
            throw new BusinessException(409, "早鸟票配置已改变");
        }
        if (type.isEarlyBird() && acceptedAt == null)
            throw new BusinessException(409, "请使用秒杀入口");
        Event event = eventMapper.selectForShare(type.getEventId());
        // 普通票按票种串行检查累计限额。秒杀已在受理时取得唯一购买资格。
        if (acceptedAt == null) type = ticketTypeService.lockTicket(type.getId());
        Order existing = lambdaQuery()
                .eq(Order::getUserId, userId)
                .eq(Order::getRequestKey, request.requestKey()).one();
        if (existing != null) {
            return replay(userId, request, existing);
        }
        LocalDateTime now = LocalDateTime.now(clock);
        // 排队期间跨越停售时间，按受理时间判断；活动已开始则不能再出票。
        LocalDateTime saleTime = acceptedAt == null ? now : acceptedAt;
        if (!"PUBLISHED".equals(event.getStatus()) || saleTime.isBefore(type.opens(event))
                || !saleTime.isBefore(type.closes(event)) || !now.isBefore(event.getStartsAt())) {
            throw new BusinessException(409, "当前不在售票时间内");
        }
        int occupied = acceptedAt == null ? baseMapper.countOccupied(userId, request.ticketTypeId()) : 0;
        if (occupied + request.quantity() > type.getPerUserLimit()) {
            throw new BusinessException(409, "超过该票种的每人购买上限");
        }
        if (ticketTypeService.reserve(request.ticketTypeId(), request.quantity()) == 0) {
            throw new BusinessException(409, "余票不足");
        }
        Order order = new Order();
        order.setRequestKey(request.requestKey());
        order.setUserId(userId);
        order.setEventId(event.getId());
        order.setTicketTypeId(type.getId());
        order.setEventTitle(event.getTitle());
        order.setSaleMode(type.getSaleMode());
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
        publisher.publishEvent(new OrderCreated(order.getId()));
        return detail(userId, order.getId());
    }

    /** 请求重试只返回原订单，禁止用同一个编号更换票种或数量。 */
    private OrderVO replay(long userId, BookingDTO request, Order existing) {
        if (existing.getTicketTypeId() != request.ticketTypeId() || existing.getQuantity() != request.quantity()) {
            throw new BusinessException(409, "请求编号已用于另一笔购买，请刷新后重试");
        }
        return detail(userId, existing.getId());
    }

    /** 校验普通用户角色，查询其最近的订单。 */
    @Override
    public List<OrderVO> mine(long userId) {
        userService.requireRole(userId, "USER");
        return lambdaQuery().eq(Order::getUserId, userId)
                .orderByDesc(Order::getCreatedAt, Order::getId)
                .last("LIMIT 100").list().stream().map(this::toOrderVO).toList();
    }

    private OrderVO toOrderVO(Order order) {
        if (order == null) return null;
        OrderVO view = new OrderVO();
        BeanUtils.copyProperties(order, view);
        return view;
    }

    /** 只读取属于当前用户的订单，并补充该订单的电子票。 */
    @Override
    public OrderVO detail(long userId, String id) {
        userService.requireRole(userId, "USER");
        OrderVO order = toOrderVO(lambdaQuery()
                .eq(Order::getId, id).eq(Order::getUserId, userId).one());
        if (order == null) {
            throw new BusinessException(404, "订单不存在");
        }
        order.setTickets(ticketService.selectByOrder(id));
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
        boolean paid = lambdaUpdate().eq(Order::getId, id).eq(Order::getStatus, "PENDING")
                .set(Order::getStatus, "PAID").set(Order::getPaidAt, now).update();
        if (!paid) throw new IllegalStateException("支付状态发生变化");
        for (int i = 0; i < order.getQuantity(); i++) {
            Ticket ticket = new Ticket();
            // 主键由 MP 生成，核销凭证仍使用独立的随机码。
            ticket.setOrderId(id);
            ticket.setCode(UUID.randomUUID().toString().replace("-", ""));
            ticket.setStatus("VALID");
            ticketService.save(ticket);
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
        if (limit <= 0) return List.of();
        return lambdaQuery().select(Order::getId)
                .eq(Order::getStatus, "PENDING").le(Order::getExpiresAt, now)
                .orderByAsc(Order::getExpiresAt).last("LIMIT " + limit)
                .list().stream().map(Order::getId).toList();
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
        boolean closed = lambdaUpdate().eq(Order::getId, order.getId()).eq(Order::getStatus, "PENDING")
                .set(Order::getStatus, "CLOSED").set(Order::getClosedAt, LocalDateTime.now(clock)).update();
        if (!closed) {
            return;
        }
        if (ticketTypeService.release(order.getTicketTypeId(), order.getQuantity()) != 1) {
            throw new IllegalStateException("库存释放与订单预占记录不一致");
        }
        logStock(order, "RELEASE");
        if (order.getSaleMode() == SaleMode.SECKILL) {
            String id = earlyRequestService.byOrder(order.getId());
            if (id == null || !earlyRequestService.close(order.getId()))
                throw new IllegalStateException("秒杀订单缺少有效申请");
            qualifications.release(order.getTicketTypeId(), order.getUserId(), id);
            earlyStock.releaseAfterCommit(order.getTicketTypeId(), order.getUserId(), "early_" + id);
        }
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
        TicketCheckVO ticket = ticketService.selectForCheckIn(code);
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
        if (!ticketService.markUsed(ticket.getId(), organizerId, now)) {
            throw new BusinessException(409, "票券状态已变化，请刷新后重试");
        }
        return new CheckInVO("核销成功", false, ticket.getEventTitle(), ticket.getTicketName());
    }

    /** 校验主办方角色，只返回其活动对应的订单。 */
    @Override
    public List<OrderVO> organizerOrders(long organizerId) {
        userService.requireRole(organizerId, "ORGANIZER");
        return baseMapper.selectByOrganizer(organizerId);
    }

    /** 不传状态时包含已关闭订单，供活动时间修改校验使用。 */
    @Override
    public long countForEvent(long eventId, String... statuses) {
        return lambdaQuery()
                .eq(Order::getEventId, eventId)
                .in(statuses.length > 0, Order::getStatus, (Object[]) statuses).count();
    }
}
