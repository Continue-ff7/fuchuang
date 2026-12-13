package com.fuchang.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fuchang.common.BusinessException;
import com.fuchang.dto.EventFormDTO;
import com.fuchang.dto.TicketTypeDTO;
import com.fuchang.entity.Event;
import com.fuchang.entity.TicketType;
import com.fuchang.mapper.EventMapper;
import com.fuchang.mapper.TicketTypeMapper;
import com.fuchang.service.IEventService;
import com.fuchang.service.IEventCacheService;
import com.fuchang.service.IUserService;
import com.fuchang.vo.EventVO;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EventServiceImpl extends ServiceImpl<EventMapper, Event> implements IEventService {
    private final TicketTypeMapper ticketTypeMapper;
    private final Clock clock;
    private final IUserService userService;
    private final IEventCacheService eventCacheService;

    public EventServiceImpl(TicketTypeMapper ticketTypeMapper, Clock clock, IUserService userService,
                            IEventCacheService eventCacheService) {
        this.ticketTypeMapper = ticketTypeMapper;
        this.clock = clock;
        this.userService = userService;
        this.eventCacheService = eventCacheService;
    }

    /** 分页查询已发布活动；当前列表直接查库，不使用详情缓存。 */
    @Override
    public List<EventVO> browse(String category, String keyword, int page) {
        int offset = (Math.max(1, Math.min(page, 10000)) - 1) * 24;
        return baseMapper.selectBrowse(category, keyword, 24, offset);
    }

    /** 读取基础详情并校验可见性，再补充实时票种、库存和成交数量。 */
    @Override
    public EventVO detail(long id, Long organizerId) {
        if (id <= 0) throw new BusinessException(400, "活动 ID 必须大于 0");
        EventVO event = eventCacheService.getDetail(id);
        if (event == null) {
            throw new BusinessException(404, "活动不存在");
        }
        boolean owner = organizerId != null && event.getOrganizerId().equals(organizerId);
        if (!"PUBLISHED".equals(event.getStatus()) && !owner) {
            throw new BusinessException(404, "活动尚未发布");
        }
        // 实时票务信息不写入详情缓存，避免购票后页面仍显示缓存中的旧库存。
        List<TicketType> tickets = ticketTypeMapper.selectByEvent(id);
        event.setTickets(tickets);
        event.setMinPriceCents(tickets.stream().mapToInt(TicketType::getPriceCents).min().orElse(0));
        event.setAvailableStock(tickets.stream().mapToInt(TicketType::getAvailableStock).sum());
        event.setPaidOrders(baseMapper.selectPaidOrders(id));
        return event;
    }

    /** 校验主办方角色，查询其自己的活动。 */
    @Override
    public List<EventVO> mine(long organizerId) {
        userService.requireRole(organizerId, "ORGANIZER");
        return baseMapper.selectByOrganizer(organizerId);
    }

    /** 事务内创建草稿和票种；提交后清理同 ID 的缓存，避免残留空值标记。 */
    @Override
    @Transactional
    public EventVO create(long organizerId, EventFormDTO request) {
        userService.requireRole(organizerId, "ORGANIZER");
        if (!Set.of("音乐现场", "脱口秀", "展览", "沙龙").contains(request.category())) {
            throw new BusinessException(400, "不支持的活动分类");
        }
        if (!request.endsAt().isAfter(request.startsAt())
                || !request.startsAt().isAfter(LocalDateTime.now(clock))
                || !request.saleEndsAt().isAfter(request.saleStartsAt())
                || request.saleEndsAt().isAfter(request.startsAt())) {
            throw new BusinessException(400, "请检查活动时间及售票区间，售票须在活动开始前结束");
        }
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
        for (TicketTypeDTO input : request.tickets()) {
            TicketType type = new TicketType();
            type.setEventId(event.getId());
            type.setName(input.name());
            type.setPriceCents(input.priceCents());
            type.setTotalStock(input.stock());
            type.setAvailableStock(input.stock());
            type.setPerUserLimit(input.perUserLimit());
            ticketTypeMapper.insert(type);
        }
        eventCacheService.evictAfterCommit(event.getId());
        return detail(event.getId(), organizerId);
    }

    /** 校验活动归属和状态并发布；仅在数据库提交后删除缓存。 */
    @Override
    @Transactional
    public void publish(long id, long organizerId) {
        userService.requireRole(organizerId, "ORGANIZER");
        if (baseMapper.publish(id, organizerId, LocalDateTime.now(clock)) == 0) {
            throw new BusinessException(409, "活动不属于你、已发布或售票时间已过");
        }
        eventCacheService.evictAfterCommit(id);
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
