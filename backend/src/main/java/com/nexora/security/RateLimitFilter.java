package com.nexora.security;

import com.nexora.common.AppProps;
import com.nexora.common.TenantContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.filter.OncePerRequestFilter;

/** Fixed-window limiter for AI and credential endpoints. Uses Redis when enabled, memory otherwise. */
@Slf4j
public class RateLimitFilter extends OncePerRequestFilter {
    private final AppProps props;
    private final StringRedisTemplate redis;
    private final Map<String, Integer> local = new ConcurrentHashMap<>();
    private long localWindow;

    public RateLimitFilter(AppProps props, StringRedisTemplate redis) {
        this.props = props;
        this.redis = redis;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
        String path = req.getRequestURI();
        String key = null;
        int limit = 0;
        if ("POST".equals(req.getMethod())) {
            TenantContext.Ctx ctx = TenantContext.get();
            boolean ai = path.startsWith("/api/v1/ai/") || path.startsWith("/api/v1/workflows/copilot")
                    || path.equals("/api/v1/documents") || path.startsWith("/api/v1/anomalies/scan");
            if (ai && ctx != null) {
                key = "ai:" + ctx.userId();
                limit = props.rateLimit().aiPerMinute();
            } else if (path.matches("/api/v1/auth/(login|register|forgot-password|reset-password|accept-invitation)")) {
                key = "auth:" + req.getRemoteAddr();
                limit = props.rateLimit().authPerMinute();
            }
        }
        if (key != null && hit(key) > limit) {
            res.setStatus(429);
            res.setContentType("application/json");
            res.getWriter().write("{\"success\":false,\"error\":{\"code\":\"RATE_LIMITED\",\"message\":\"Too many requests. Please wait a minute and try again.\"}}");
            return;
        }
        chain.doFilter(req, res);
    }

    private long hit(String key) {
        long window = System.currentTimeMillis() / 60_000;
        if (props.redisEnabled()) {
            try {
                String k = "nexora:rate:" + key + ":" + window;
                Long n = redis.opsForValue().increment(k);
                if (n != null && n == 1) redis.expire(k, Duration.ofMinutes(2));
                return n == null ? 0 : n;
            } catch (RuntimeException e) {
                log.warn("Redis unavailable for rate limiting, using in-memory counter: {}", e.getMessage());
            }
        }
        synchronized (local) {
            if (window != localWindow) {
                local.clear();
                localWindow = window;
            }
            return local.merge(key, 1, Integer::sum);
        }
    }
}
