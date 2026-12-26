package com.fuchang.controller;

import com.fuchang.dto.*;
import com.fuchang.service.IFollowService;
import com.fuchang.vo.*;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api")
public class FollowController {
    private final IFollowService follows;

    @PutMapping("/follows/{id}")
    public Result<Void> follow(@AuthenticationPrincipal UserDTO me, @PathVariable long id) {
        follows.change(me.id(), id, true);
        return Result.ok();
    }

    @DeleteMapping("/follows/{id}")
    public Result<Void> unfollow(@AuthenticationPrincipal UserDTO me, @PathVariable long id) {
        follows.change(me.id(), id, false);
        return Result.ok();
    }

    @GetMapping("/follows")
    public Result<List<FollowCard>> mine(@AuthenticationPrincipal UserDTO me) {
        return Result.ok(follows.mine(me.id()));
    }

    @GetMapping("/follows/common/{id}")
    public Result<List<FollowCard>> common(@AuthenticationPrincipal UserDTO me, @PathVariable long id) {
        return Result.ok(follows.common(me.id(), id));
    }

    @GetMapping("/social/{id}/status")
    public Result<FollowStatus> status(@AuthenticationPrincipal UserDTO me, @PathVariable long id) {
        return Result.ok(follows.status(me.id(), id));
    }

    @GetMapping("/social/{id}/fans")
    public Result<List<FollowCard>> fans(@AuthenticationPrincipal UserDTO me, @PathVariable long id,
                                        @RequestParam(defaultValue = "0") long before) {
        return Result.ok(follows.fans(me.id(), id, before));
    }
}
