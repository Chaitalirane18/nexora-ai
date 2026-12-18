package com.nexora.security;

import com.nexora.common.AppProps;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;
import javax.crypto.SecretKey;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class JwtService {
    public record Subject(UUID userId, UUID orgId) {}

    private final SecretKey key;
    private final int minutes;

    public JwtService(AppProps props, Environment env) {
        String secret = props.jwt().secret();
        if (secret == null || secret.isBlank()) {
            if (env.acceptsProfiles(Profiles.of("prod"))) throw new IllegalStateException("JWT_SECRET must be set in production");
            log.warn("JWT_SECRET is not set; using a random key. Access tokens will be invalidated on restart.");
            byte[] random = new byte[48];
            new SecureRandom().nextBytes(random);
            key = Keys.hmacShaKeyFor(random);
        } else {
            key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        }
        minutes = props.jwt().accessMinutes();
    }

    public String issue(UUID userId, UUID orgId) {
        Instant now = Instant.now();
        return Jwts.builder().subject(userId.toString()).claim("org", orgId.toString())
                .issuedAt(Date.from(now)).expiration(Date.from(now.plusSeconds(minutes * 60L))).signWith(key).compact();
    }

    /** Throws JwtException if the token is invalid or expired. */
    public Subject parse(String token) {
        Claims c = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
        return new Subject(UUID.fromString(c.getSubject()), UUID.fromString(c.get("org", String.class)));
    }
}
