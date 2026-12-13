package com.fuchang;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.scheduling.annotation.EnableScheduling;

@EnableScheduling
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class FuchangApplication {
    /** 启动 Spring Boot 应用；类上的 EnableScheduling 启用定时任务。 */
    public static void main(String[] args) {
        SpringApplication.run(FuchangApplication.class, args);
    }
}
