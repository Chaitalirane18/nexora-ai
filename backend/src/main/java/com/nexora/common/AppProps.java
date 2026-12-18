package com.nexora.common;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("nexora")
public record AppProps(Jwt jwt, boolean cookieSecure, String corsOrigins, String appUrl, boolean logLinks,
        boolean redisEnabled, RateLimit rateLimit, String storageDir, String tesseract,
        Ai ai, Embedding embedding, Forecast forecast) {
    public record Jwt(String secret, int accessMinutes, int refreshDays) {}
    public record RateLimit(int aiPerMinute, int authPerMinute) {}
    public record Ai(String provider, String apiKey, String model, String baseUrl) {}
    public record Embedding(String provider, String apiKey, String model, String baseUrl) {}
    public record Forecast(String url, String key) {}
}
