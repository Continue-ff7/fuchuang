package com.fuchang.config;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

@Data
@Validated
@Component
@ConfigurationProperties(prefix = "app.event-cache")
public class EventCacheProperties {
    @NotBlank
    private String keyPrefix = "fc:cache:event:detail:";
    /** 同一活动共用同一把锁，不同活动互不阻塞。 */
    @NotBlank
    private String lockKeyPrefix = "fc:lock:event:detail:";
    /** 等锁的最大时长，不是锁持有时间，也不包含 SQL 执行时间。 */
    @Min(1)
    private long lockWaitMillis = 1000;
    @Min(1)
    private int ttlSeconds = 1800;
    @Min(0)
    private int jitterSeconds = 300;
    @Min(1)
    private int nullTtlSeconds = 60;
}
