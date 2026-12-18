package com.nexora.common;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Paginated read models. SQL fragments are compile-time constants; all user input goes through bind parameters. */
@Component
@RequiredArgsConstructor
public class SqlPages {
    private final JdbcTemplate jdbc;

    public PageResponse<Map<String, Object>> query(String select, String fromWhere, String orderBy, List<Object> params, int page, int size) {
        int s = Math.clamp(size, 1, 200), p = Math.max(page, 0);
        long total = jdbc.queryForObject("SELECT count(*) " + fromWhere, Long.class, params.toArray());
        List<Object> all = new ArrayList<>(params);
        all.add(s);
        all.add((long) p * s);
        List<Map<String, Object>> items = jdbc.queryForList("SELECT " + select + " " + fromWhere + " ORDER BY " + orderBy + " LIMIT ? OFFSET ?", all.toArray());
        return new PageResponse<>(items, p, s, total, (int) ((total + s - 1) / s));
    }

    public static String like(String q) {
        return "%" + q.trim().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }
}
