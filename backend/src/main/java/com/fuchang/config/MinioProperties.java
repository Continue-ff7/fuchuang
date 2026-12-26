package com.fuchang.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Component
@ConfigurationProperties("app.minio")
public class MinioProperties {
    private String endpoint;
    private String bucket;
    private String accessKey;
    private String secretKey;
}
