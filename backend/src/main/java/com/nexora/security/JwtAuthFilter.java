package com.nexora.security;

import com.nexora.common.TenantContext;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.slf4j.MDC;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

@RequiredArgsConstructor
public class JwtAuthFilter extends OncePerRequestFilter {
    private final JwtService jwt;
    private final AccessResolver access;

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
        String header = req.getHeader("Authorization");
        try {
            if (header != null && header.startsWith("Bearer ")) {
                try {
                    JwtService.Subject c = jwt.parse(header.substring(7));
                    access.resolve(c.userId(), c.orgId()).ifPresent(ctx -> {
                        TenantContext.set(ctx);
                        MDC.put("org", ctx.orgId().toString());
                        MDC.put("user", ctx.userId().toString());
                        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(ctx, null,
                                ctx.permissions().stream().map(SimpleGrantedAuthority::new).toList()));
                    });
                } catch (JwtException | IllegalArgumentException ignored) {
                    // Invalid token: the request continues unauthenticated and is rejected with 401.
                }
            }
            chain.doFilter(req, res);
        } finally {
            TenantContext.clear();
            MDC.clear();
        }
    }
}
