package com.fuchang.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fuchang.common.BusinessException;
import com.fuchang.config.EventCacheProperties;
import com.fuchang.dto.EventFormDTO;
import com.fuchang.dto.UpdateEventDTO;
import com.fuchang.dto.CopyEventDTO;
import com.fuchang.dto.TicketTypeDTO;
import com.fuchang.entity.Event;
import com.fuchang.entity.TicketType;
import com.fuchang.mapper.EventMapper;
import com.fuchang.service.IEarlyRequestService;
import com.fuchang.service.IOrderService;
import com.fuchang.event.EarlyScheduleChanged;
import com.fuchang.event.EventVisibilityChanged;
import com.fuchang.enums.SaleMode;
import org.springframework.context.ApplicationEventPublisher;
import com.fuchang.service.ITicketTypeService;
import com.fuchang.service.IEventService;
import com.fuchang.service.IFeedService;
import com.fuchang.service.FeedCardCache;
import com.fuchang.service.IMediaService;
import com.fuchang.service.IEventCacheService;
import com.fuchang.service.IUserService;
import com.fuchang.vo.EventVO;
import com.fuchang.vo.EventEditVO;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EventServiceImpl extends ServiceImpl<EventMapper, Event> implements IEventService {
    private final ITicketTypeService ticketTypeService;
    private final IOrderService orderService;
    private final IEarlyRequestService earlyRequestService;
    private final ApplicationEventPublisher publisher;
    private final IMediaService media;
    private final IFeedService feeds;
    private final FeedCardCache cards;
    private final Clock clock;
    private final IUserService userService;
    private final IEventCacheService eventCacheService;
    private final EventCacheProperties cacheProperties;

    public EventServiceImpl(IOrderService orderService, ITicketTypeService ticketTypeService, Clock clock, IUserService userService,
                            IEventCacheService eventCacheService, EventCacheProperties cacheProperties,
                            IEarlyRequestService earlyRequestService, ApplicationEventPublisher publisher, IMediaService media,
                            IFeedService feeds, FeedCardCache cards) {
        this.cards = cards;
        this.feeds = feeds;
        this.media = media;
        this.orderService = orderService;
        this.earlyRequestService = earlyRequestService;
        this.publisher = publisher;
        this.ticketTypeService = ticketTypeService;
        this.clock = clock;
        this.userService = userService;
        this.eventCacheService = eventCacheService;
        this.cacheProperties = cacheProperties;
    }

    /** 分页查询已发布活动；当前列表直接查库，不使用详情缓存。 */
    @Override
    public List<EventVO> browse(String category, String keyword, int page) {
        int offset = (Math.max(1, Math.min(page, 10000)) - 1) * 24;
        List<EventVO> events = baseMapper.selectBrowse(category, keyword, 24, offset);
        events.forEach(event -> event.setHot(cacheProperties.isHot(event.getId())));
        return events;
    }

    /** 精选配置来自平台；没有配置时返回空列表，不拼接空 IN 条件。 */
    @Override
    public List<EventVO> hotEvents() {
        if (cacheProperties.getHotEventIds() == null || cacheProperties.getHotEventIds().isEmpty()) return List.of();
        List<EventVO> events = baseMapper.selectHotEvents(cacheProperties.getHotEventIds(), LocalDateTime.now(clock));
        events.forEach(event -> event.setHot(true));
        return events;
    }

    /** 读取基础详情并校验可见性，再补充实时票种、库存和成交数量。 */
    @Override
    public EventVO detail(long id, Long organizerId) {
        if (id <= 0) throw new BusinessException(400, "活动 ID 必须大于 0");
        EventVO event = eventCacheService.getDetail(id);
        if (event == null) {
            throw new BusinessException(404, "活动不存在");
        }
        event.setHot(cacheProperties.isHot(id));
        boolean owner = organizerId != null && event.getOrganizerId().equals(organizerId);
        if (!"PUBLISHED".equals(event.getStatus()) && !owner) {
            throw new BusinessException(404, "活动尚未发布");
        }
        // 实时票务信息不写入详情缓存，避免购票后页面仍显示缓存中的旧库存。
        List<TicketType> tickets = ticketTypeService.selectByEvent(id);
        event.setTickets(tickets);
        event.setMinPriceCents(tickets.stream().mapToInt(TicketType::getPriceCents).min().orElse(0));
        event.setAvailableStock(tickets.stream().mapToInt(TicketType::getAvailableStock).sum());
        event.setPaidOrders(orderService.countForEvent(id, "PAID"));
        return event;
    }

    /** 校验主办方角色，查询其自己的活动。 */
    @Override
    public List<EventVO> mine(long organizerId) {
        userService.requireRole(organizerId, "ORGANIZER");
        return baseMapper.selectByOrganizer(organizerId);
    }

    /** 编辑回显只查数据库，不填充公共缓存；其他主办方不能读取该入口。 */
    @Override
    public EventEditVO editDetail(long id, long organizerId) {
        userService.requireRole(organizerId, "ORGANIZER");
        if (id <= 0) throw new BusinessException(400, "活动 ID 必须大于 0");
        EventVO event = baseMapper.selectDetail(id);
        if (event == null || !event.getOrganizerId().equals(organizerId)) {
            throw new BusinessException(404, "活动不存在或不属于你");
        }
        EventEditVO view = new EventEditVO();
        BeanUtils.copyProperties(event, view);
        view.setTickets(ticketTypeService.selectByEvent(id));
        boolean editableState = "DRAFT".equals(event.getStatus())
                || ("PUBLISHED".equals(event.getStatus()) && event.getEndsAt().isAfter(LocalDateTime.now(clock)));
        long orders = orderService.countForEvent(id);
        boolean processing = earlyRequestService.processing(id) > 0;
        view.setScheduleEditable(editableState && orders == 0 && !processing);
        view.setScheduleEditReason(!editableState ? "活动已结束或当前状态不允许修改，请复制为新草稿"
                : processing ? "有秒杀申请排队中，暂不能修改时间"
                : orders > 0 ? "已产生订单（含已关闭订单），不能直接修改时间"
                : "尚未产生订单，可重新设置活动及售票时间（北京时间）");
        return view;
    }

    /**
     * 锁定活动行后修改介绍；尚未产生订单时也可调整时间，不改变状态、票种和库存。
     * 与购票共用活动行锁，避免检查场馆可修改后又并发产生订单。
     * READ_COMMITTED 保证等待活动行锁后，能看见前一购票事务刚提交的订单。
     * 提交后删缓存，不在更新接口中重新写缓存；回滚时保留旧缓存。
     */
    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void updateIntroduction(long id, long organizerId, UpdateEventDTO request) {
        userService.requireRole(organizerId, "ORGANIZER");
        if (id <= 0) throw new BusinessException(400, "活动 ID 必须大于 0");
        Event event = baseMapper.selectForUpdate(id);
        if (event == null || !event.getOrganizerId().equals(organizerId)) {
            throw new BusinessException(404, "活动不存在或不属于你");
        }
        if (!Set.of("DRAFT", "PUBLISHED").contains(event.getStatus())
                || ("PUBLISHED".equals(event.getStatus()) && !event.getEndsAt().isAfter(LocalDateTime.now(clock)))) {
            throw new BusinessException(409, "当前活动状态或结束时间不允许编辑");
        }
        UpdateEventDTO form = new UpdateEventDTO(request.title().trim(), request.venue().trim(),
                request.address().trim(), request.description().trim(), request.startsAt(), request.endsAt(),
                request.saleStartsAt(), request.saleEndsAt());
        int timeFields = (form.startsAt() == null ? 0 : 1) + (form.endsAt() == null ? 0 : 1)
                + (form.saleStartsAt() == null ? 0 : 1) + (form.saleEndsAt() == null ? 0 : 1);
        if (timeFields != 0 && timeFields != 4) {
            throw new BusinessException(400, "修改时间时必须同时提交活动开始、结束及开售、停售时间");
        }
        boolean timeChanged = timeFields == 4 && (!event.getStartsAt().equals(form.startsAt())
                || !event.getEndsAt().equals(form.endsAt()) || !event.getSaleStartsAt().equals(form.saleStartsAt())
                || !event.getSaleEndsAt().equals(form.saleEndsAt()));
        if (timeChanged) {
            if (orderService.countForEvent(id) > 0) {
                throw new BusinessException(409, "已产生订单（含已关闭订单），不能直接修改时间");
            }
            validateSchedule(form.startsAt(), form.endsAt(), form.saleStartsAt(), form.saleEndsAt());
        }
        boolean locationChanged = !event.getVenue().equals(form.venue())
                || !event.getAddress().equals(form.address());
        if (locationChanged && orderService.countForEvent(id, "PENDING", "PAID") > 0) {
            throw new BusinessException(409, "已有待支付或已支付订单，不能直接修改场馆或地址");
        }
        if (earlyRequestService.processing(id) > 0) throw new BusinessException(409, "有早鸟申请处理中，稍后再编辑");
        boolean earlyChanged = request.earlyStartsAt() != null || request.earlyEndsAt() != null;
        if (earlyChanged || timeChanged) {
            TicketType sale = ticketTypeService.selectByEvent(id).stream()
                    .filter(TicketType::isEarlyBird).findFirst().orElse(null);
            if (earlyChanged && (sale == null || orderService.countForEvent(id) > 0))
                throw new BusinessException(409, "没有秒杀票或已有历史订单，不能改秒杀时间");
            if (sale != null) {
                LocalDateTime start = earlyChanged ? request.earlyStartsAt() : sale.getSaleStartsAt();
                LocalDateTime end = earlyChanged ? request.earlyEndsAt() : sale.getSaleEndsAt();
                validateWindow(start, end, timeChanged ? form.startsAt() : event.getStartsAt());
                if (earlyChanged) ticketTypeService.changeWindow(sale.getId(), start, end);
            }
        }
        baseMapper.updateIntroduction(id, organizerId, form);
        if (request.posterId() != null) {
            String url = media.bind(organizerId, "poster", request.posterId(), id, event.getPoster());
            lambdaUpdate().eq(Event::getId, id).set(Event::getPoster, url).update();
        }
        if ((timeChanged || earlyChanged) && "PUBLISHED".equals(event.getStatus())) {
            publisher.publishEvent(new EarlyScheduleChanged(id));
        }
        eventCacheService.evictAfterCommit(id);
        if ("PUBLISHED".equals(event.getStatus())) cards.eventChanged(id);
    }

    /** 事务内创建草稿和票种；提交后清理同 ID 的缓存，避免残留空值标记。 */
    @Override
    @Transactional
    public EventVO create(long organizerId, EventFormDTO request) {
        userService.requireRole(organizerId, "ORGANIZER");
        if (!Set.of("音乐现场", "脱口秀", "展览", "沙龙").contains(request.category())) {
            throw new BusinessException(400, "不支持的活动分类");
        }
        validateSchedule(request.startsAt(), request.endsAt(), request.saleStartsAt(), request.saleEndsAt());
        return saveDraft(organizerId, request);
    }

    /** 新建、修改时间与复制统一使用此校验，避免三个入口接受不同的时间规则。 */
    private void validateSchedule(LocalDateTime startsAt, LocalDateTime endsAt,
                                  LocalDateTime saleStartsAt, LocalDateTime saleEndsAt) {
        if (startsAt == null || endsAt == null || saleStartsAt == null || saleEndsAt == null
                || !endsAt.isAfter(startsAt) || !startsAt.isAfter(LocalDateTime.now(clock))
                || !saleEndsAt.isAfter(saleStartsAt) || saleEndsAt.isAfter(startsAt)) {
            throw new BusinessException(400, "请检查活动时间及售票区间，售票须在活动开始前结束");
        }
    }

    /** 两项都省略时跟随活动窗口，显式配置时允许早于普通票开售。 */
    private void validateWindow(LocalDateTime start, LocalDateTime end, LocalDateTime show) {
        if (start == null && end == null) return;
        if (start == null || end == null || !start.isBefore(end) || end.isAfter(show))
            throw new BusinessException(400, "秒杀时间须成对填写，开售早于停售且停售不晚于开场");
    }

    /** 在调用方已有事务内保存新草稿和全新票种；新库存等于配置总库存。 */
    private EventVO saveDraft(long organizerId, EventFormDTO request) {
        Event event = new Event();
        event.setOrganizerId(organizerId);
        event.setTitle(request.title());
        event.setCategory(request.category());
        event.setCity(request.city());
        event.setVenue(request.venue());
        event.setAddress(request.address());
        event.setDescription(request.description());
        event.setStartsAt(request.startsAt());
        event.setEndsAt(request.endsAt());
        event.setSaleStartsAt(request.saleStartsAt());
        event.setSaleEndsAt(request.saleEndsAt());
        event.setStatus("DRAFT");
        event.setTheme(theme(request.category()));
        event.setCreatedAt(LocalDateTime.now(clock));
        save(event);
        // 草稿已有数据库 ID 后绑定，后面的票种校验失败会一起回滚。
        if (request.posterId() != null) {
            String url = media.bind(organizerId, "poster", request.posterId(), event.getId(), null);
            lambdaUpdate().eq(Event::getId, event.getId()).set(Event::getPoster, url).update();
        }
        boolean hasEarlyBird = false;
        for (TicketTypeDTO input : request.tickets()) {
            TicketType type = new TicketType();
            type.setEventId(event.getId());
            type.setName(input.name().strip());
            type.setSaleMode(input.saleMode() == null ? SaleMode.NORMAL : input.saleMode());
            if (type.isEarlyBird()) {
                validateWindow(input.saleStartsAt(), input.saleEndsAt(), event.getStartsAt());
                type.setSaleStartsAt(input.saleStartsAt());
                type.setSaleEndsAt(input.saleEndsAt());
                if (hasEarlyBird) throw new BusinessException(400, "每场活动只能设置一个早鸟票种");
                hasEarlyBird = true;
            }
            type.setPriceCents(input.priceCents());
            type.setTotalStock(input.stock());
            type.setAvailableStock(input.stock());
            type.setPerUserLimit(type.isEarlyBird() ? 1 : input.perUserLimit());
            ticketTypeService.save(type);
        }
        eventCacheService.evictAfterCommit(event.getId());
        return detail(event.getId(), organizerId);
    }

    /**
     * 只复制自己的已结束活动。原活动、订单、电子票和库存流水均不修改。
     * 内容与票种配置沿用，新活动 ID/票种 ID 全新生成，新场次时间必须重新确认。
     */
    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public EventVO copyExpired(long id, long organizerId, CopyEventDTO request) {
        userService.requireRole(organizerId, "ORGANIZER");
        if (id <= 0) throw new BusinessException(400, "活动 ID 必须大于 0");
        Event source = baseMapper.selectForUpdate(id);
        if (source == null || !source.getOrganizerId().equals(organizerId)) {
            throw new BusinessException(404, "活动不存在或不属于你");
        }
        if (!Set.of("DRAFT", "PUBLISHED", "OFFLINE").contains(source.getStatus())
                || source.getEndsAt().isAfter(LocalDateTime.now(clock))) {
            throw new BusinessException(409, "仅支持将已结束的活动复制为新草稿");
        }
        validateSchedule(request.startsAt(), request.endsAt(), request.saleStartsAt(), request.saleEndsAt());
        List<TicketTypeDTO> tickets = ticketTypeService.selectByEvent(id).stream()
                .map(type -> new TicketTypeDTO(type.getName(), type.getPriceCents(), type.getTotalStock(), type.getPerUserLimit(),
                        type.getSaleMode(), null, null))
                .toList();
        if (tickets.isEmpty()) throw new BusinessException(409, "原活动没有票种，无法复制");
        EventFormDTO draft = new EventFormDTO(request.title().trim(), source.getCategory(), source.getCity(),
                source.getVenue(), source.getAddress(), source.getDescription(), request.startsAt(), request.endsAt(),
                request.saleStartsAt(), request.saleEndsAt(), tickets);
        return saveDraft(organizerId, draft);
    }

    /** 校验活动归属和状态并发布；仅在数据库提交后删除缓存。 */
    @Override
    @Transactional
    public void publish(long id, long organizerId) {
        userService.requireRole(organizerId, "ORGANIZER");
        if (baseMapper.publish(id, organizerId, LocalDateTime.now(clock)) == 0) {
            throw new BusinessException(409, "活动不属于你、已发布或售票时间已过");
        }
        publisher.publishEvent(new EarlyScheduleChanged(id));
        eventCacheService.evictAfterCommit(id);
        // 只有草稿首次发布成功才写动态，和活动状态共享同一个事务。
        feeds.publish(id, organizerId);
    }

    /** 与购票的活动共享锁协调。下架只停止新交易，已有订单、票据及原动态全部保留。 */
    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void setListed(long id, long organizerId, boolean listed) {
        userService.requireRole(organizerId, "ORGANIZER");
        Event event = baseMapper.selectForUpdate(id);
        if (event == null || !event.getOrganizerId().equals(organizerId)) {
            throw new BusinessException(404, "活动不存在或不属于你");
        }
        String target = listed ? "PUBLISHED" : "OFFLINE";
        if (target.equals(event.getStatus())) return;
        String expected = listed ? "OFFLINE" : "PUBLISHED";
        if (!expected.equals(event.getStatus())) throw new BusinessException(409, "草稿请先发布");
        if (!listed && earlyRequestService.processing(id) > 0) {
            throw new BusinessException(409, "仍有早鸟票申请在处理，请稍后再下架");
        }
        boolean updated = lambdaUpdate().eq(Event::getId, id).eq(Event::getStatus, expected)
                .set(Event::getStatus, target).update();
        if (!updated) throw new BusinessException(409, "活动状态已变化，请刷新后重试");
        eventCacheService.evictAfterCommit(id);
        cards.eventChanged(id);
        // 恢复不重复调用 publish，避免重复推送、重置阅读状态或违反动态唯一约束。
        publisher.publishEvent(new EventVisibilityChanged(id, listed));
    }

    /** 将活动分类映射为前端使用的主题颜色标识。 */
    private String theme(String category) {
        return switch (category) {
            case "音乐现场" -> "blue";
            case "脱口秀" -> "orange";
            case "展览" -> "purple";
            default -> "green";
        };
    }
}
