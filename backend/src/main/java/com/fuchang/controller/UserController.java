package com.fuchang.controller;

import com.fuchang.dto.LoginFormDTO;
import com.fuchang.dto.RegisterFormDTO;
import com.fuchang.dto.Result;
import com.fuchang.dto.SendCodeDTO;
import com.fuchang.dto.SmsLoginDTO;
import com.fuchang.dto.UserDTO;
import com.fuchang.service.IUserService;
import com.fuchang.vo.LoginVO;
import com.fuchang.vo.SmsCodeVO;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class UserController {
    private final IUserService userService;

    // 构造函数方法的注入 == @Autowire
    public UserController(IUserService userService) {
        this.userService = userService;
    }

    /** 密码登录入口：校验请求参数，返回随机 Token 和用户信息。 */
    @PostMapping("/login")
    public Result<LoginVO> login(@Valid @RequestBody LoginFormDTO request) {
        return Result.ok(userService.login(request));
    }

    /** 验证码发送入口：取请求来源 IP，交给业务层执行限流与发送。 */
    @PostMapping("/code")
    public Result<SmsCodeVO> sendCode(@Valid @RequestBody SendCodeDTO request, HttpServletRequest servletRequest) {
        return Result.ok(userService.sendCode(request.phone(), servletRequest.getRemoteAddr()));
    }

    /** 短信登录入口：校验验证码，首次登录时自动注册普通用户。 */
    @PostMapping("/sms-login")
    public Result<LoginVO> smsLogin(@Valid @RequestBody SmsLoginDTO request) {
        return Result.ok(userService.smsLogin(request));
    }

    /** 密码注册入口：创建普通用户，成功后同时返回登录状态。 */
    @PostMapping("/register")
    public Result<LoginVO> register(@Valid @RequestBody RegisterFormDTO request) {
        return Result.ok(userService.register(request));
    }

    /** 返回过滤器已识别的当前用户，不从前端接收用户身份。 */
    @GetMapping("/me")
    public Result<UserDTO> me(@AuthenticationPrincipal UserDTO user) {
        return Result.ok(user);
    }

    /** 退出当前登录：提取 Token，删除其对应的 Redis 登录记录。 */
    @PostMapping("/logout")
    public Result<Void> logout(@RequestHeader("Authorization") String header) {
        userService.logout(header.startsWith("Bearer ") ? header.substring(7) : header);
        return Result.ok();
    }
}
