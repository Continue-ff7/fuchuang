package com.fuchang.controller;

import com.fuchang.dto.CheckInDTO;
import com.fuchang.dto.EventFormDTO;
import com.fuchang.dto.Result;
import com.fuchang.dto.UserDTO;
import com.fuchang.service.IEventService;
import com.fuchang.service.IOrderService;
import com.fuchang.vo.CheckInVO;
import com.fuchang.vo.EventVO;
import com.fuchang.vo.OrderVO;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/organizer")
public class OrganizerController {
    private final IEventService eventService;
    private final IOrderService orderService;

    public OrganizerController(IEventService eventService, IOrderService orderService) {
        this.eventService = eventService;
        this.orderService = orderService;
    }

    /** 查询当前主办方创建的活动，包括草稿。 */
    @GetMapping("/events")
    public Result<List<EventVO>> events(@AuthenticationPrincipal UserDTO user) {
        return Result.ok(eventService.mine(user.id()));
    }

    /** 为当前主办方创建活动草稿及票种。 */
    @PostMapping("/events")
    public Result<EventVO> create(@AuthenticationPrincipal UserDTO user,
                                  @Valid @RequestBody EventFormDTO request) {
        return Result.ok(eventService.create(user.id(), request));
    }

    /** 发布当前主办方的活动，成功后失效详情缓存。 */
    @PostMapping("/events/{id}/publish")
    public Result<Void> publish(@AuthenticationPrincipal UserDTO user, @PathVariable long id) {
        eventService.publish(id, user.id());
        return Result.ok();
    }

    /** 查询当前主办方活动产生的业务订单。 */
    @GetMapping("/orders")
    public Result<List<OrderVO>> orders(@AuthenticationPrincipal UserDTO user) {
        return Result.ok(orderService.organizerOrders(user.id()));
    }

    /** 提交票码核销，业务层校验主办方归属与核销时间。 */
    @PostMapping("/check-in")
    public Result<CheckInVO> checkIn(@AuthenticationPrincipal UserDTO user,
                                    @Valid @RequestBody CheckInDTO request) {
        return Result.ok(orderService.checkIn(user.id(), request.code()));
    }
}
