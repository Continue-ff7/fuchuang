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
@ConfigurationProperties(prefix = "app.auth")
public class AuthProperties {
    @NotBlank
    private String keyPrefix = "fc:auth:";
    @Min(1)
    private int tokenTtlMinutes = 30;
    @Min(1)
    private int codeTtlSeconds = 120;
    @Min(1)
    private int resendSeconds = 60;
    @Min(1)
    private int maxCodeAttempts = 5;
    @Min(1)
    private int ipWindowSeconds = 3600;
    @Min(1)
    private int ipMaxSends = 20;
    @Min(1)
    private int phoneDailyMaxSends = 10;
}
