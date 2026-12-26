package com.fuchang.controller;

import com.fuchang.dto.Result;
import com.fuchang.dto.UserDTO;
import com.fuchang.service.IFeedService;
import com.fuchang.service.IFeedReadService;
import com.fuchang.service.FeedStreams;
import java.util.List;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import com.fuchang.vo.FeedPage;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/feed")
public class FeedController {
    private final IFeedService feeds;
    private final IFeedReadService reads;
    private final FeedStreams streams;

    @GetMapping("/unread")
    public Result<Long> unread(@AuthenticationPrincipal UserDTO me) {
        return Result.ok(reads.unread(me.id()));
    }

    @PostMapping("/read")
    public Result<Void> read(@AuthenticationPrincipal UserDTO me, @RequestBody List<Long> ids) {
        reads.mark(me.id(), ids);
        return Result.ok();
    }

    /** SSE 保持流式 HTTP 响应，不能包成一次性的 Result JSON。 */
    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@AuthenticationPrincipal UserDTO me, @RequestHeader("Authorization") String header,
                             HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store, no-transform");
        response.setHeader("X-Accel-Buffering", "no");
        return streams.open(me.id(), header.replaceFirst("^Bearer ", ""));
    }

    /** 首次不传游标，后续将上一页返回的 maxTime 和 offset 原样传回。 */
    @GetMapping
    public Result<FeedPage> inbox(@AuthenticationPrincipal UserDTO me,
                                  @RequestParam(defaultValue = "9007199254740991") long maxTime,
                                  @RequestParam(defaultValue = "0") long offset,
                                  @RequestParam(defaultValue = "6") int size) {
        return Result.ok(feeds.inbox(me.id(), maxTime, offset, size));
    }
}
