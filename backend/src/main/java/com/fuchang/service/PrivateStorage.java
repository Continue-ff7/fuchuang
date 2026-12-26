package com.fuchang.service;

import com.fuchang.common.BusinessException;
import com.fuchang.config.MinioProperties;
import io.minio.*;
import java.io.ByteArrayInputStream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PrivateStorage {
    private final MinioProperties config;
    private MinioClient client;

    /** 首次访问时初始化，未配置密钥时不影响原有登录、交易等业务。 */
    private synchronized MinioClient client() {
        if (client == null) {
            if (config.getAccessKey().isBlank() || config.getSecretKey().isBlank())
                throw new BusinessException(503, "请配置 MinIO 访问密钥");
            client = MinioClient.builder().endpoint(config.getEndpoint())
                    .credentials(config.getAccessKey(), config.getSecretKey()).build();
        }
        return client;
    }

    public void put(String key, byte[] bytes, String mime) throws Exception {
        client().putObject(PutObjectArgs.builder().bucket(config.getBucket()).object(key)
                .contentType(mime).stream(new ByteArrayInputStream(bytes), bytes.length, -1).build());
    }

    public byte[] read(String key) throws Exception {
        try (var data = client().getObject(GetObjectArgs.builder().bucket(config.getBucket()).object(key).build())) {
            return data.readAllBytes();
        }
    }

    public void delete(String key) throws Exception {
        client().removeObject(RemoveObjectArgs.builder().bucket(config.getBucket()).object(key).build());
    }
}
