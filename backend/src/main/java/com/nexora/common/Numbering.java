package com.nexora.common;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** Concurrency-safe document numbers, scoped to the current organization. */
@Service
@RequiredArgsConstructor
public class Numbering {
    private final JdbcTemplate jdbc;

    public String next(String kind) {
        Long v = jdbc.queryForObject("""
                INSERT INTO document_counters(organization_id, kind, value) VALUES (?, ?, 1)
                ON CONFLICT (organization_id, kind) DO UPDATE SET value = document_counters.value + 1
                RETURNING value""", Long.class, TenantContext.orgId(), kind);
        return "%s-%05d".formatted(kind, v);
    }
}
