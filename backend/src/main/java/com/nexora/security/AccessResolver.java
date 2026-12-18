package com.nexora.security;

import com.nexora.common.TenantContext;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** Resolves role and permissions from the database on every request, so revocations apply immediately. */
@Service
@RequiredArgsConstructor
public class AccessResolver {
    private final JdbcTemplate jdbc;

    public Optional<TenantContext.Ctx> resolve(UUID userId, UUID orgId) {
        Set<String> perms = new HashSet<>();
        String[] role = new String[1];
        jdbc.query("""
                SELECT r.name, rp.permission_code, u.super_admin FROM user_roles ur
                JOIN roles r ON r.id = ur.role_id JOIN users u ON u.id = ur.user_id
                LEFT JOIN role_permissions rp ON rp.role_id = ur.role_id
                WHERE ur.user_id = ? AND ur.organization_id = ? AND ur.active""", rs -> {
            role[0] = rs.getString(1);
            if (rs.getString(2) != null) perms.add(rs.getString(2));
            if (rs.getBoolean(3)) perms.add("PLATFORM_ADMIN");
        }, userId, orgId);
        return role[0] == null ? Optional.empty() : Optional.of(new TenantContext.Ctx(userId, orgId, role[0], Set.copyOf(perms)));
    }
}
