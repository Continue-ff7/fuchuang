package com.fuchang.controller;

import com.fuchang.dto.BookingDTO;
import com.fuchang.dto.Result;
import com.fuchang.dto.UserDTO;
import com.fuchang.service.IOrderService;
import com.fuchang.vo.OrderVO;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/orders")
public class OrderController {
    private final IOrderService orderService;

    public OrderController(IOrderService orderService) {
        this.orderService = orderService;
    }

    /** 当前普通用户提交购票请求，身份由安全上下文提供。 */
    @PostMapping
    public Result<OrderVO> book(@AuthenticationPrincipal UserDTO user,
                                @Valid @RequestBody BookingDTO request) {
        return Result.ok(orderService.book(user.id(), request));
    }

    /** 查询当前普通用户的最近订单。 */
    @GetMapping
    public Result<List<OrderVO>> mine(@AuthenticationPrincipal UserDTO user) {
        return Result.ok(orderService.mine(user.id()));
    }

    /** 查询当前用户的一笔订单及电子票，业务层检查订单归属。 */
    @GetMapping("/{id}")
    public Result<OrderVO> detail(@AuthenticationPrincipal UserDTO user, @PathVariable String id) {
        return Result.ok(orderService.detail(user.id(), id));
    }

    /** 调用模拟支付流程，不对接真实支付渠道。 */
    @PostMapping("/{id}/pay")
    public Result<OrderVO> pay(@AuthenticationPrincipal UserDTO user, @PathVariable String id) {
        return Result.ok(orderService.pay(user.id(), id));
    }

    /** 取消当前用户的待支付订单，并在事务内释放库存。 */
    @PostMapping("/{id}/cancel")
    public Result<Void> cancel(@AuthenticationPrincipal UserDTO user, @PathVariable String id) {
        orderService.cancel(user.id(), id);
        return Result.ok();
    }
}
