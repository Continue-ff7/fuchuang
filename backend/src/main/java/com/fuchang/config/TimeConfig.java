package com.fuchang.config;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class TimeConfig {
    /** 提供上海时区的统一时钟，业务通过它判断售票、超时和核销时间。 */
    @Bean
    Clock clock() { return Clock.system(ZoneId.of("Asia/Shanghai")); }
}
