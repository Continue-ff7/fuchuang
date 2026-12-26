package com.fuchang.controller;

import com.fuchang.dto.Result;
import com.fuchang.dto.UserDTO;
import com.fuchang.service.IPointsService;
import com.fuchang.vo.PointsVO;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/points")
public class PointsController {
    private final IPointsService points;

    @PostMapping("/sign")
    public Result<Integer> sign(@AuthenticationPrincipal UserDTO me) {
        return Result.ok(points.sign(me.id()));
    }

    @GetMapping
    public Result<PointsVO> overview(@AuthenticationPrincipal UserDTO me,
                                    @RequestParam(required = false) LocalDate before) {
        return Result.ok(points.overview(me.id(), before));
    }
}
