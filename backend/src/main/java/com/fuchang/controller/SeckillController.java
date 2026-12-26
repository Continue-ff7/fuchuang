package com.fuchang.controller;

import lombok.RequiredArgsConstructor;
import com.fuchang.dto.BookingDTO;
import com.fuchang.dto.Result;
import com.fuchang.dto.UserDTO;
import com.fuchang.service.IEarlyService;
import com.fuchang.vo.EarlyResult;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/orders/early")
@RequiredArgsConstructor
public class SeckillController {
    private final IEarlyService early;

    /** 复用请求编号预扣库存；只有受理事务提交后才返回申请结果。 */
    @PostMapping
    public Result<EarlyResult> submit(@AuthenticationPrincipal UserDTO user, @Valid @RequestBody BookingDTO request) {
        return Result.ok(early.submit(user.id(), request));
    }

    /** 按申请号查询，并校验申请属于当前登录用户。 */
    @GetMapping("/{id}")
    public Result<EarlyResult> result(@AuthenticationPrincipal UserDTO user, @PathVariable String id) {
        return Result.ok(early.result(user.id(), id));
    }

    /** 刷新页面或更换设备后恢复当前资格。 */
    @GetMapping("/ticket/{ticket}")
    public Result<EarlyResult> current(@AuthenticationPrincipal UserDTO user, @PathVariable long ticket) {
        return Result.ok(early.current(user.id(), ticket));
    }
}
