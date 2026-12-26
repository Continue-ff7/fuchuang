package com.fuchang.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fuchang.dto.Result;
import com.fuchang.filter.TokenFilter;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
public class SecurityConfig {
    /** 禁用 TokenFilter 的普通 Servlet 自动注册，使它只在安全过滤器链中执行。 */
    @Bean
    FilterRegistrationBean<TokenFilter> tokenFilterRegistration(TokenFilter filter) {
        var registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    /** 注册 BCrypt 密码编码器，用于生成密码哈希和校验密码。 */
    @Bean
    static PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(); }

    /**
     * 配置公开接口、普通用户和主办方权限，以及统一的 401、403 响应。
     * 不使用 HttpSession 保存身份；将 TokenFilter 加入安全过滤器链。
     */
    @Bean
    SecurityFilterChain security(HttpSecurity http, TokenFilter filter, ObjectMapper objectMapper) throws Exception {
        return http.csrf(csrf -> csrf.disable())
                .sessionManagement(sessions -> sessions.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/auth/organizer", "/api/auth/login", "/api/auth/register", "/api/auth/code", "/api/auth/sms-login", "/api/health").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/files/*", "/api/profiles/*", "/api/events", "/api/events/*").permitAll()
                        .requestMatchers("/api/organizer/**").hasRole("ORGANIZER")
                        .requestMatchers("/api/points", "/api/points/**", "/api/feed", "/api/feed/**", "/api/follows/**", "/api/orders", "/api/orders/**").hasRole("USER")
                        .anyRequest().authenticated())
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((request, response, error) -> {
                            response.setStatus(401); response.setContentType("application/json;charset=UTF-8");
                            objectMapper.writeValue(response.getWriter(), Result.fail("请先登录"));
                        })
                        .accessDeniedHandler((request, response, error) -> {
                            response.setStatus(403); response.setContentType("application/json;charset=UTF-8");
                            objectMapper.writeValue(response.getWriter(), Result.fail("当前账号没有操作权限"));
                        }))
                .addFilterBefore(filter, UsernamePasswordAuthenticationFilter.class).build();
    }
}
