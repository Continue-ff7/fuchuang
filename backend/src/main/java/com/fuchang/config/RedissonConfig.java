package com.fuchang.config;

import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;
import org.redisson.config.SingleServerConfig;
import org.springframework.boot.autoconfigure.data.redis.RedisProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

/** Redisson 只负责分布式锁；缓存内容仍由 StringRedisTemplate 读写。 */
@Configuration
public class RedissonConfig {
    /** 复用 spring.data.redis 的连接配置，无需再填一份地址和密码。 */
    @Bean(destroyMethod = "shutdown")
    RedissonClient redissonClient(RedisProperties properties) {
        Config config = new Config();
        config.setThreads(2).setNettyThreads(2);
        // 未指定固定 leaseTime 时，由看门狗续期；最终仍须在 finally 中主动释放。
        config.setLockWatchdogTimeout(30000);
        String scheme = properties.getSsl().isEnabled() ? "rediss://" : "redis://";
        SingleServerConfig server = config.useSingleServer()
                .setAddress(scheme + properties.getHost() + ":" + properties.getPort())
                .setDatabase(properties.getDatabase())
                .setConnectionMinimumIdleSize(1).setConnectionPoolSize(8)
                .setSubscriptionConnectionMinimumIdleSize(1).setSubscriptionConnectionPoolSize(4);
        if (properties.getTimeout() != null) {
            server.setTimeout(Math.toIntExact(properties.getTimeout().toMillis()));
        }
        if (properties.getConnectTimeout() != null) {
            server.setConnectTimeout(Math.toIntExact(properties.getConnectTimeout().toMillis()));
        }
        if (StringUtils.hasText(properties.getUsername())) server.setUsername(properties.getUsername());
        if (StringUtils.hasText(properties.getPassword())) server.setPassword(properties.getPassword());
        return Redisson.create(config);
    }
}
