package com.fuchang.config;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.ArrayList;
import java.util.List;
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
    /** 平台精选活动，不是浏览热度排行；最多预热 50 个活动。 */
    @Size(max = 50)
    private List<@Positive Long> hotEventIds = new ArrayList<>();
    @Min(1)
    private int hotLogicalTtlSeconds = 120;
    /** 逻辑过期后最多继续使用旧介绍的时长，防止刷新失败后永久返回旧值。 */
    @Min(1)
    private int hotMaxStaleSeconds = 300;
    private boolean warmupEnabled = true;
    /** 本地一级缓存只保存尚未逻辑过期的热门基础详情。 */
    private boolean localEnabled = true;
    @Min(1)
    private int localTtlSeconds = 5;
    @Min(1)
    private long localMaximumSize = 1000;

    /** 缓存策略以平台配置为准，不信任客户端参数或缓存里残留的热门标记。 */
    public boolean isHot(long id) {
        return hotEventIds != null && hotEventIds.contains(id);
    }
}
