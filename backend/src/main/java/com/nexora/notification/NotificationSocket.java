package com.nexora.notification;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexora.common.AppProps;
import com.nexora.security.AccessResolver;
import com.nexora.security.JwtService;
import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;

/**
 * /ws — the client authenticates with its access token as the first message (kept out of the URL so it
 * never lands in access logs), then receives a ping whenever a notification is created for it.
 */
@Slf4j
@Configuration
@EnableWebSocket
public class NotificationSocket extends TextWebSocketHandler implements WebSocketConfigurer {
    private record Key(UUID orgId, UUID userId) {}

    private final JwtService jwt;
    private final AccessResolver access;
    private final AppProps props;
    private final ObjectMapper json;
    private final Map<Key, Set<WebSocketSession>> sessions = new ConcurrentHashMap<>();

    public NotificationSocket(JwtService jwt, AccessResolver access, AppProps props, ObjectMapper json) {
        this.jwt = jwt;
        this.access = access;
        this.props = props;
        this.json = json;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(this, "/ws").setAllowedOrigins(props.corsOrigins().split(","));
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws IOException {
        if (session.getAttributes().containsKey("key")) return;
        try {
            JwtService.Subject s = jwt.parse(json.readTree(message.getPayload()).path("token").asText());
            if (access.resolve(s.userId(), s.orgId()).isEmpty()) throw new IllegalArgumentException();
            Key key = new Key(s.orgId(), s.userId());
            session.getAttributes().put("key", key);
            WebSocketSession safe = new ConcurrentWebSocketSessionDecorator(session, 5000, 64 * 1024);
            session.getAttributes().put("safe", safe);
            sessions.computeIfAbsent(key, k -> ConcurrentHashMap.newKeySet()).add(safe);
            safe.sendMessage(new TextMessage("{\"type\":\"READY\"}"));
        } catch (RuntimeException e) {
            session.close(CloseStatus.POLICY_VIOLATION);
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        Object key = session.getAttributes().get("key");
        if (key instanceof Key k) sessions.computeIfPresent(k, (x, set) -> {
            set.remove(session.getAttributes().get("safe"));
            return set.isEmpty() ? null : set;
        });
    }

    public void push(UUID orgId, UUID userId, Map<String, ?> payload) {
        for (WebSocketSession s : sessions.getOrDefault(new Key(orgId, userId), Set.of())) {
            try {
                s.sendMessage(new TextMessage(json.writeValueAsString(payload)));
            } catch (IOException | RuntimeException e) {
                log.debug("Could not push notification: {}", e.getMessage());
            }
        }
    }
}
