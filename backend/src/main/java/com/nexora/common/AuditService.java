package com.nexora.common;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AuditService {
    private final JdbcTemplate jdbc;

    public void log(String action, String entityType, UUID entityId, String details) {
        TenantContext.Ctx c = TenantContext.require();
        log(c.orgId(), c.userId(), action, entityType, entityId, details);
    }

    public void log(UUID orgId, UUID userId, String action, String entityType, UUID entityId, String details) {
        String d = details != null && details.length() > 1000 ? details.substring(0, 1000) : details;
        jdbc.update("INSERT INTO audit_logs(id, organization_id, user_id, action, entity_type, entity_id, details) VALUES (gen_random_uuid(),?,?,?,?,?,?)",
                orgId, userId, action, entityType, entityId, d);
    }
}
