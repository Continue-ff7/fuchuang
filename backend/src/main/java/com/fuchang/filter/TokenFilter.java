package com.fuchang.filter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fuchang.dto.Result;
import com.fuchang.dto.UserDTO;
import com.fuchang.service.IUserService;
import com.fuchang.service.IRedisAuthService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.dao.DataAccessException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class TokenFilter extends OncePerRequestFilter {
    private final IUserService userService;
    private final ObjectMapper objectMapper;

    private final IRedisAuthService sessions;

    public TokenFilter(IUserService userService, ObjectMapper objectMapper, IRedisAuthService sessions) {
        this.sessions = sessions;
        this.userService = userService;
        this.objectMapper = objectMapper;
    }

    /**
     * 提取 Token，从 Redis 读取用户，主动操作时续期，再写入安全上下文。
     * 本过滤器恢复身份，接口是否允许访问由后续 Spring Security 规则判断。
     */
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.length() < 200) {
            UserDTO user;
            try {
                String token = header.startsWith("Bearer ") ? header.substring(7) : header;
                String path = request.getRequestURI().substring(request.getContextPath().length());
                boolean passive = path.equals("/api/feed/stream") || path.equals("/api/feed/unread");
                user = passive ? sessions.peek(token) : userService.authenticate(token);
            } catch (DataAccessException error) {
                response.setStatus(503);
                response.setContentType("application/json;charset=UTF-8");
                objectMapper.writeValue(response.getWriter(), Result.fail("登录服务暂时不可用，请检查 Redis 连接"));
                return;
            }
            if (user != null) {
                var authentication = new UsernamePasswordAuthenticationToken(user, null,
                        List.of(new SimpleGrantedAuthority("ROLE_" + user.role())));
                SecurityContextHolder.getContext().setAuthentication(authentication);
            }
        }
        chain.doFilter(request, response);
    }
}
