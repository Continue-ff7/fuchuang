package com.fuchang.controller;

import com.fuchang.dto.Result;
import com.fuchang.dto.UserDTO;
import com.fuchang.service.IEventService;
import com.fuchang.vo.EventVO;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/events")
public class EventController {
    private final IEventService eventService;

    public EventController(IEventService eventService) {
        this.eventService = eventService;
    }

    /** 公开查询活动列表，支持分类、关键字和分页筛选。 */
    @GetMapping
    public Result<List<EventVO>> browse(@RequestParam(defaultValue = "") String category,
                                       @RequestParam(defaultValue = "") String keyword,
                                       @RequestParam(defaultValue = "1") int page) {
        return Result.ok(eventService.browse(category, keyword, page));
    }

    /** 查询活动详情；允许匿名浏览已发布活动，主办方可预览自己的草稿。 */
    /** 首页热门区域：只公开已发布且未结束的精选活动。 */
    @GetMapping("/hot")
    public Result<List<EventVO>> hot() {
        return Result.ok(eventService.hotEvents());
    }

    @GetMapping("/{id}")
    public Result<EventVO> detail(@PathVariable long id, @AuthenticationPrincipal UserDTO user) {
        return Result.ok(eventService.detail(id, user == null ? null : user.id()));
    }
}
