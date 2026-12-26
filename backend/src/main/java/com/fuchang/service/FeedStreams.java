package com.fuchang.service;

import com.fuchang.dto.UserDTO;
import java.io.IOException;
import java.util.Set;
import java.util.concurrent.*;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Component
public class FeedStreams {
    private final ConcurrentMap<Long, Set<Client>> online = new ConcurrentHashMap<>();
    private final IRedisAuthService sessions;
    private final Executor executor;

    // 不用 record，防止默认 toString 输出会话凭证。
    private static final class Client {
        final String token;
        final SseEmitter stream = new SseEmitter(30 * 60_000L);
        Client(String token) { this.token = token; }
    }

    public FeedStreams(IRedisAuthService sessions, @Qualifier("feedStreamExecutor") Executor executor) {
        this.sessions = sessions;
        this.executor = executor;
    }

    /** 每个标签页一个连接。所有结束路径都只移除当前连接。 */
    public SseEmitter open(long user, String token) {
        Client client = new Client(token);
        SseEmitter stream = client.stream;
        stream.onCompletion(() -> remove(user, client));
        stream.onTimeout(() -> close(user, client));
        stream.onError(error -> remove(user, client));
        online.compute(user, (id, clients) -> {
            if (clients == null) clients = ConcurrentHashMap.newKeySet();
            clients.add(client);
            return clients;
        });
        send(user, client, "ready");
        return stream;
    }

    /** 只发刷新信号。连接/线程池不可用不影响投递进度，重连后重新核对未读。 */
    public void changed(long user, String event) {
        Set<Client> clients = online.get(user);
        if (clients == null) return;
        for (Client client : clients) {
            try {
                executor.execute(() -> send(user, client, event));
            } catch (RejectedExecutionException busy) {
                // 拥塞时丢弃提示，后续心跳、重连或页面刷新恢复。
            }
        }
    }

    private void send(long user, Client client, String event) {
        try {
            UserDTO identity = sessions.peek(client.token);
            if (identity == null || identity.id() != user || !"USER".equals(identity.role())) {
                close(user, client);
                return;
            }
            client.stream.send(SseEmitter.event().name(event).data("1"));
        } catch (IOException | RuntimeException error) {
            close(user, client);
        }
    }

    @Scheduled(fixedDelay = 25000)
    public void heartbeat() {
        online.keySet().forEach(id -> changed(id, "heartbeat"));
    }

    public void logout(String token) {
        online.forEach((id, clients) -> clients.forEach(client -> {
            if (client.token.equals(token)) close(id, client);
        }));
    }

    private void close(long user, Client client) {
        remove(user, client);
        client.stream.complete();
    }

    private void remove(long user, Client client) {
        online.computeIfPresent(user, (id, clients) -> {
            clients.remove(client);
            return clients.isEmpty() ? null : clients;
        });
    }
}
