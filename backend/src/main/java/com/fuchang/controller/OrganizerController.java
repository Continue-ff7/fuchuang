package com.fuchang.controller;

import com.fuchang.dto.CheckInDTO;
import com.fuchang.dto.EventFormDTO;
import com.fuchang.dto.UpdateEventDTO;
import com.fuchang.dto.CopyEventDTO;
import com.fuchang.dto.Result;
import com.fuchang.dto.UserDTO;
import com.fuchang.service.IEventService;
import com.fuchang.service.IOrderService;
import com.fuchang.vo.CheckInVO;
import com.fuchang.vo.EventVO;
import com.fuchang.vo.EventEditVO;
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

    /** 编辑页面回显：从数据库读取当前主办方的活动，不依赖公共详情缓存。 */
    @GetMapping("/events/{id}")
    public Result<EventEditVO> editDetail(@AuthenticationPrincipal UserDTO user, @PathVariable long id) {
        return Result.ok(eventService.editDetail(id, user.id()));
    }

    /** 保存介绍及允许修改的时间；数据库提交后触发缓存删除。 */
    @PutMapping("/events/{id}")
    public Result<Void> update(@AuthenticationPrincipal UserDTO user, @PathVariable long id,
                               @Valid @RequestBody UpdateEventDTO request) {
        eventService.updateIntroduction(id, user.id(), request);
        return Result.ok();
    }

    /** 复制自己的已结束活动，使用新时间创建独立草稿，需另行发布。 */
    @PostMapping("/events/{id}/copy")
    public Result<EventVO> copy(@AuthenticationPrincipal UserDTO user, @PathVariable long id,
                                @Valid @RequestBody CopyEventDTO request) {
        return Result.ok(eventService.copyExpired(id, user.id(), request));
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

    @PostMapping("/events/{id}/unlist")
    public Result<Void> unlist(@AuthenticationPrincipal UserDTO user, @PathVariable long id) {
        eventService.setListed(id, user.id(), false);
        return Result.ok();
    }

    @PostMapping("/events/{id}/relist")
    public Result<Void> relist(@AuthenticationPrincipal UserDTO user, @PathVariable long id) {
        eventService.setListed(id, user.id(), true);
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
