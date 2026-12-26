package com.fuchang;

import com.fuchang.config.MinioProperties;
import com.fuchang.service.PrivateStorage;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** 实际使用 SDK 请求本机临时 HTTP 服务，避免测试读写真实私有桶。 */
class PrivateStorageTest {
    @Test
    void sdkUsesSignedRequestsAndBucketPath() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        var data = new AtomicReference<byte[]>();
        server.createContext("/", exchange -> {
            try (exchange) {
                String path = exchange.getRequestURI().getPath();
                if (exchange.getRequestHeaders().getFirst("Authorization") == null) {
                    exchange.sendResponseHeaders(403,-1);
                } else if (path.equals("/fuchang") || path.equals("/fuchang/")) {
                    byte[] body = "<LocationConstraint>us-east-1</LocationConstraint>".getBytes();
                    exchange.getResponseHeaders().add("Content-Type","application/xml");
                    exchange.sendResponseHeaders(200,body.length);
                    exchange.getResponseBody().write(body);
                } else if (!path.equals("/fuchang/avatar/1/a.png")) {
                    exchange.sendResponseHeaders(404,-1);
                } else if (exchange.getRequestMethod().equals("PUT")) {
                    data.set(exchange.getRequestBody().readAllBytes());
                    exchange.getResponseHeaders().add("ETag","test");
                    exchange.sendResponseHeaders(200,-1);
                } else if (exchange.getRequestMethod().equals("GET")) {
                    exchange.sendResponseHeaders(200,data.get().length);
                    exchange.getResponseBody().write(data.get());
                } else {
                    data.set(null);
                    exchange.sendResponseHeaders(204,-1);
                }
            }
        });
        server.start();
        try {
            var config = new MinioProperties();
            config.setEndpoint("http://127.0.0.1:"+server.getAddress().getPort());
            config.setBucket("fuchang");
            config.setAccessKey("test-access");
            config.setSecretKey("test-secret");
            var storage = new PrivateStorage(config);
            String key = "avatar/1/a.png";
            byte[] expected = {1,2,3};
            storage.put(key, expected, "image/png");
            assertArrayEquals(expected, storage.read(key));
            storage.delete(key);
            assertNull(data.get());
        } finally {
            server.stop(0);
        }
    }
}
