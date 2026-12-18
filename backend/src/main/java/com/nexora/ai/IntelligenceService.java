package com.nexora.ai;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexora.common.*;
import com.nexora.notification.NotificationService;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Demand forecasting and anomaly detection, backed by the Python ai-service. */
@Slf4j
@Service
public class IntelligenceService {
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final NotificationService notifications;
    private final AuditService audit;
    private final RestClient http;

    public IntelligenceService(JdbcTemplate jdbc, ObjectMapper json, NotificationService notifications, AuditService audit, AppProps props) {
        this.jdbc = jdbc;
        this.json = json;
        this.notifications = notifications;
        this.audit = audit;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(20));
        this.http = RestClient.builder().requestFactory(factory).baseUrl(props.forecast().url())
                .defaultHeader("X-Internal-Key", props.forecast().key()).build();
    }

    private Map<String, Object> call(String path, Object body) {
        try {
            String raw = http.post().uri(path).contentType(MediaType.APPLICATION_JSON).body(json.writeValueAsString(body)).retrieve().body(String.class);
            return json.readValue(raw, new TypeReference<>() {});
        } catch (RestClientException | JsonProcessingException e) {
            log.warn("ai-service call {} failed: {}", path, e.toString());
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AI_SERVICE_UNAVAILABLE", "The forecasting service is not reachable. Start ai-service and try again.");
        }
    }

    public Map<String, Object> forecast(UUID productId, int weeks) {
        if (weeks < 1 || weeks > 26) throw ApiException.bad("Horizon must be between 1 and 26 weeks");
        UUID org = TenantContext.orgId();
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT p.name, p.sku, p.min_stock AS "minStock", coalesce((SELECT sum(quantity) FROM inventory WHERE product_id = p.id), 0) AS stock
                FROM products p WHERE p.id = ? AND p.organization_id = ? AND p.deleted_at IS NULL""", productId, org);
        if (rows.isEmpty()) throw ApiException.notFound("Product");
        Map<String, Object> product = rows.getFirst();
        // Complete weeks only, starting at the product's first sale, with zero-filled gaps.
        List<Map<String, Object>> history = jdbc.queryForList("""
                WITH sold AS (
                  SELECT date_trunc('week', o.order_date)::date AS w, sum(i.quantity) AS q FROM sales_order_items i JOIN sales_orders o ON o.id = i.sales_order_id
                  WHERE o.organization_id = ? AND i.product_id = ? AND o.status = 'CONFIRMED' AND o.order_date >= current_date - 728 GROUP BY 1)
                SELECT g::date::text AS week, coalesce(sold.q, 0)::int AS units
                FROM generate_series((SELECT min(w) FROM sold), date_trunc('week', current_date) - interval '1 week', interval '1 week') g
                LEFT JOIN sold ON sold.w = g::date ORDER BY g""", org, productId);
        Map<String, Object> result = new LinkedHashMap<>(call("/forecast", Map.of(
                "weekly", history.stream().map(h -> h.get("units")).toList(), "horizon_weeks", weeks)));
        result.put("product", product);
        result.put("history", history);
        result.put("horizonWeeks", weeks);
        if ("ok".equals(result.get("status"))) {
            double demand = ((Number) result.get("predicted_demand")).doubleValue();
            long stock = ((Number) product.get("stock")).longValue(), min = ((Number) product.get("minStock")).longValue();
            long reorder = Math.max(0, (long) Math.ceil(demand + min - stock));
            result.put("recommendedQuantity", reorder);
            result.put("recommendation", reorder > 0
                    ? "Order about %d units: estimated demand of %.0f over %d week(s) plus a minimum level of %d, less %d in stock.".formatted(reorder, demand, weeks, min, stock)
                    : "No reorder suggested: current stock of %d covers estimated demand of %.0f plus the minimum level of %d.".formatted(stock, demand, min));
        }
        return result;
    }

    private record Finding(String type, String severity, double score, String reason, String recommendation, List<Map<String, String>> related, String fingerprint) {}

    @SuppressWarnings("unchecked")
    public int scan() {
        UUID org = TenantContext.orgId();
        List<Map<String, Object>> series = new ArrayList<>();
        series.add(series("SALES_DROP", "drop", jdbc.queryForList("""
                SELECT to_char(m, 'YYYY-MM') AS label, coalesce(sum(o.subtotal - o.discount), 0) AS value, NULL AS id
                FROM generate_series(date_trunc('month', current_date) - interval '18 months', date_trunc('month', current_date) - interval '1 month', interval '1 month') m
                LEFT JOIN sales_orders o ON o.organization_id = ? AND o.status = 'CONFIRMED' AND date_trunc('month', o.order_date) = m
                GROUP BY m HAVING m >= (SELECT date_trunc('month', min(order_date)) FROM sales_orders WHERE organization_id = ?) ORDER BY m""", org, org)));
        series.add(series("EXPENSE_SPIKE", "spike", jdbc.queryForList("""
                SELECT to_char(date_trunc('month', expense_date), 'YYYY-MM') AS label, sum(amount) AS value, NULL AS id
                FROM expenses WHERE organization_id = ? AND expense_date >= current_date - 540 GROUP BY 1 ORDER BY 1""", org)));
        series.add(series("LARGE_TRANSACTION", "spike", jdbc.queryForList("""
                SELECT number AS label, total AS value, id::text AS id FROM invoices
                WHERE organization_id = ? AND status <> 'VOID' AND issue_date >= current_date - 365 ORDER BY issue_date""", org)));
        series.add(series("UNUSUAL_STOCK_MOVEMENT", "spike", jdbc.queryForList("""
                SELECT p.sku || ' on ' || m.created_at::date AS label, abs(m.quantity) AS value, m.id::text AS id
                FROM stock_movements m JOIN products p ON p.id = m.product_id
                WHERE m.organization_id = ? AND m.type = 'ADJUSTMENT' AND m.created_at >= now() - interval '365 days' ORDER BY m.created_at""", org)));

        List<Finding> findings = new ArrayList<>();
        List<Map<String, Object>> results = (List<Map<String, Object>>) call("/anomalies", Map.of("series", series)).get("results");
        for (Map<String, Object> r : results) {
            String type = (String) r.get("id"), label = (String) r.get("label");
            double score = ((Number) r.get("score")).doubleValue(), value = ((Number) r.get("value")).doubleValue(), expected = ((Number) r.get("expected")).doubleValue();
            String[] text = switch (type) {
                case "SALES_DROP" -> new String[]{"Sales in %s were %.2f against a typical %.2f.", "Compare order volume and product mix for that month, and check for stock-outs or lost accounts.", "/reports"};
                case "EXPENSE_SPIKE" -> new String[]{"Expenses in %s were %.2f against a typical %.2f.", "Review the month's expense entries for one-off costs, miscoding or duplicates.", "/expenses"};
                case "LARGE_TRANSACTION" -> new String[]{"Invoice %s is for %.2f; a typical invoice is %.2f.", "Confirm the quantities, prices and approval for this invoice.", "/invoices"};
                default -> new String[]{"Stock adjustment %s moved %.0f units; a typical adjustment is %.0f.", "Check the adjustment note and reconcile with a physical count.", "/inventory"};
            };
            findings.add(new Finding(type, score >= 8 ? "HIGH" : score >= 5 ? "MEDIUM" : "LOW", score, text[0].formatted(label, value, expected), text[1],
                    List.of(Map.of("label", label, "href", text[2])), type + ":" + (r.get("point_id") != null ? r.get("point_id") : label)));
        }
        jdbc.query("""
                SELECT lower(reference) AS ref, count(*) AS n FROM expenses
                WHERE organization_id = ? AND reference IS NOT NULL AND reference <> '' GROUP BY 1 HAVING count(*) > 1""", rs -> {
            findings.add(new Finding("DUPLICATE_INVOICE_NUMBER", "HIGH", rs.getInt(2), "Reference '" + rs.getString(1).toUpperCase() + "' appears on " + rs.getInt(2) + " expense records.",
                    "Check whether the same supplier invoice was booked more than once.", List.of(Map.of("label", rs.getString(1).toUpperCase(), "href", "/expenses")), "DUP_EXPENSE:" + rs.getString(1)));
        }, org);
        jdbc.query("""
                SELECT extraction->'fields'->>'invoiceNumber' AS num, count(*) AS n FROM documents
                WHERE organization_id = ? AND coalesce(extraction->'fields'->>'invoiceNumber', '') <> '' GROUP BY 1 HAVING count(*) > 1""", rs -> {
            findings.add(new Finding("DUPLICATE_INVOICE_NUMBER", "MEDIUM", rs.getInt(2), "Invoice number '" + rs.getString(1) + "' appears in " + rs.getInt(2) + " uploaded documents.",
                    "Compare the documents before paying or booking either one.", List.of(Map.of("label", rs.getString(1), "href", "/documents")), "DUP_DOCUMENT:" + rs.getString(1)));
        }, org);

        int created = 0;
        for (Finding f : findings) {
            try {
                created += jdbc.update("""
                        INSERT INTO anomalies(id, organization_id, type, severity, score, reason, recommendation, related, fingerprint)
                        VALUES (gen_random_uuid(),?,?,?,?,?,?,?::jsonb,?) ON CONFLICT (organization_id, fingerprint) DO NOTHING""",
                        org, f.type(), f.severity(), BigDecimal.valueOf(Math.min(f.score(), 9999)), f.reason(), f.recommendation(), json.writeValueAsString(f.related()), f.fingerprint());
            } catch (JsonProcessingException e) {
                throw new IllegalStateException(e);
            }
        }
        if (created > 0) notifications.notifyPermission(org, "ANOMALY_READ", "ANOMALY", created + " new anomaly alert(s)", "Unusual patterns were detected and need review. These are not confirmed problems.", "/anomalies");
        audit.log("ANOMALY_SCAN", "Anomaly", null, created + " new findings");
        return created;
    }

    private Map<String, Object> series(String id, String direction, List<Map<String, Object>> points) {
        return Map.of("id", id, "direction", direction, "points", points.stream().map(p -> {
            Map<String, Object> m = new HashMap<>();
            m.put("label", p.get("label"));
            m.put("value", p.get("value"));
            m.put("id", p.get("id"));
            return m;
        }).toList());
    }

    public List<Map<String, Object>> anomalies() {
        return jdbc.query("""
                SELECT id, type, severity, score, reason, recommendation, related::text, status, created_at FROM anomalies
                WHERE organization_id = ? ORDER BY (status = 'OPEN') DESC, created_at DESC, score DESC LIMIT 200""", (rs, i) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", rs.getObject(1, UUID.class));
            m.put("type", rs.getString(2));
            m.put("severity", rs.getString(3));
            m.put("score", rs.getBigDecimal(4));
            m.put("reason", rs.getString(5));
            m.put("recommendation", rs.getString(6));
            try { m.put("related", json.readValue(rs.getString(7), List.class)); } catch (JsonProcessingException e) { throw new IllegalStateException(e); }
            m.put("status", rs.getString(8));
            m.put("createdAt", rs.getTimestamp(9).toInstant());
            return m;
        }, TenantContext.orgId());
    }

    public void setStatus(UUID id, String status) {
        if (jdbc.update("UPDATE anomalies SET status = ?, updated_at = now() WHERE id = ? AND organization_id = ?", status, id, TenantContext.orgId()) == 0) throw ApiException.notFound("Anomaly");
        audit.log("ANOMALY_" + status, "Anomaly", id, null);
    }
}
