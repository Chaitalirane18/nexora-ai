package com.nexora.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.nexora.common.ApiException;
import com.nexora.common.TenantContext;
import com.nexora.document.RagService;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * The only way the AI layer can read business data. Every tool is a fixed, parameterized query, is bound to the
 * caller's organization from the server-side context, and re-checks the caller's permission when executed.
 */
@Service
@RequiredArgsConstructor
public class BusinessTools {
    public record Def(String name, String description, String permission, Map<String, String> params) {}

    private static final Map<String, String> RANGE = Map.of("from", "Start date, YYYY-MM-DD. Defaults to the first day of the current month.", "to", "End date, YYYY-MM-DD. Defaults to today.");
    static final List<Def> ALL = List.of(
            new Def("revenue_summary", "Revenue, cost of goods, expenses and net profit for a date range.", "REPORT_READ", RANGE),
            new Def("compare_sales", "Compare sales this month to date with the same days of last month.", "REPORT_READ", Map.of()),
            new Def("low_stock_products", "Products with the lowest stock relative to their minimum level.", "INVENTORY_READ", Map.of()),
            new Def("outstanding_customers", "Customers with unpaid invoice balances.", "SALES_READ", Map.of()),
            new Def("supplier_purchase_volume", "Suppliers ranked by total purchase order value.", "PURCHASE_READ", Map.of()),
            new Def("top_products", "Best-selling products by revenue in a date range.", "SALES_READ", RANGE),
            new Def("sales_change_drivers", "Per-product change in sales between the last full month and the month before. Use to investigate why sales rose or fell.", "REPORT_READ", Map.of()),
            new Def("pending_purchase_orders", "Purchase orders that are not yet fully received or cancelled.", "PURCHASE_READ", Map.of()),
            new Def("search_documents", "Semantic search over the organization's uploaded business documents. Returns relevant passages with their source document.", "DOCUMENT_READ", Map.of("query", "What to search for")));

    private final NamedParameterJdbcTemplate jdbc;
    private final RagService rag;

    /** Tools the current user is allowed to see. */
    public List<Def> available() {
        Set<String> perms = TenantContext.require().permissions();
        return ALL.stream().filter(d -> perms.contains(d.permission())).toList();
    }

    public ToolResult execute(String name, JsonNode args) {
        Def def = ALL.stream().filter(d -> d.name().equals(name)).findFirst().orElseThrow(() -> ApiException.bad("Unknown tool: " + name));
        TenantContext.Ctx ctx = TenantContext.require();
        if (!ctx.permissions().contains(def.permission())) throw ApiException.forbidden("Your role does not allow access to this information");
        LocalDate today = LocalDate.now();
        LocalDate from = date(args, "from", today.withDayOfMonth(1)), to = date(args, "to", today);
        var p = new MapSqlParameterSource("org", ctx.orgId()).addValue("from", from).addValue("to", to);
        String period = from + " to " + to;
        return switch (name) {
            case "revenue_summary" -> table(name, "Financial summary, " + period, List.of("Revenue", "Cost of goods", "Expenses", "Net profit"), p, null,
                    "Revenue = confirmed order subtotals minus discounts (excluding tax). Net profit = revenue - cost of goods sold - expenses.", "/reports", """
                    WITH r AS (SELECT coalesce(sum(subtotal - discount), 0) v FROM sales_orders WHERE organization_id = :org AND status = 'CONFIRMED' AND order_date BETWEEN :from AND :to),
                    c AS (SELECT coalesce(sum(i.quantity * i.unit_cost), 0) v FROM sales_order_items i JOIN sales_orders o ON o.id = i.sales_order_id WHERE o.organization_id = :org AND o.status = 'CONFIRMED' AND o.order_date BETWEEN :from AND :to),
                    e AS (SELECT coalesce(sum(amount), 0) v FROM expenses WHERE organization_id = :org AND expense_date BETWEEN :from AND :to)
                    SELECT r.v, c.v, e.v, r.v - c.v - e.v FROM r, c, e""");
            case "compare_sales" -> table(name, "Sales: this month to date vs same days last month", List.of("Period", "Orders", "Revenue"), p, chart(0, 2),
                    "Confirmed orders, revenue excluding tax. Both periods cover day 1 through day " + today.getDayOfMonth() + " of their month.", "/sales", """
                    SELECT label, count(o.id), coalesce(sum(o.subtotal - o.discount), 0) FROM (VALUES
                      ('Last month', (date_trunc('month', current_date) - interval '1 month')::date, (current_date - interval '1 month')::date, 1),
                      ('This month', date_trunc('month', current_date)::date, current_date, 2)) x(label, a, b, n)
                    LEFT JOIN sales_orders o ON o.organization_id = :org AND o.status = 'CONFIRMED' AND o.order_date BETWEEN x.a AND x.b
                    GROUP BY label, n ORDER BY n""");
            case "low_stock_products" -> table(name, "Lowest-stock products", List.of("Product", "SKU", "In stock", "Minimum"), p, chart(0, 2),
                    "Stock summed across all warehouses, ordered by stock as a fraction of the minimum level.", "/inventory?lowStock=true", """
                    SELECT p.name, p.sku, coalesce(sum(i.quantity), 0), p.min_stock FROM products p LEFT JOIN inventory i ON i.product_id = p.id
                    WHERE p.organization_id = :org AND p.deleted_at IS NULL AND p.min_stock > 0
                    GROUP BY p.id ORDER BY coalesce(sum(i.quantity), 0)::numeric / p.min_stock LIMIT 10""");
            case "outstanding_customers" -> table(name, "Customers with outstanding payments", List.of("Customer", "Open invoices", "Outstanding", "Oldest due date"), p, chart(0, 2),
                    "Invoice total minus recorded payments, for unpaid and partially paid invoices.", "/invoices?outstanding=true", """
                    SELECT c.name, count(*), sum(i.total - i.paid_amount), min(i.due_date)::text FROM invoices i JOIN customers c ON c.id = i.customer_id
                    WHERE i.organization_id = :org AND i.status IN ('UNPAID','PARTIALLY_PAID') GROUP BY c.id ORDER BY 3 DESC LIMIT 15""");
            case "supplier_purchase_volume" -> table(name, "Suppliers by purchase volume", List.of("Supplier", "Orders", "Total value"), p, chart(0, 2),
                    "All-time purchase order totals, excluding draft and cancelled orders.", "/suppliers", """
                    SELECT s.name, count(*), sum(o.total) FROM purchase_orders o JOIN suppliers s ON s.id = o.supplier_id
                    WHERE o.organization_id = :org AND o.status NOT IN ('DRAFT','CANCELLED') GROUP BY s.id ORDER BY 3 DESC LIMIT 10""");
            case "top_products" -> table(name, "Top products, " + period, List.of("Product", "Units sold", "Revenue"), p, chart(0, 2),
                    "Line totals on confirmed orders in the period, before order-level discounts and tax.", "/products", """
                    SELECT p.name, sum(i.quantity), sum(i.line_total) FROM sales_order_items i JOIN sales_orders o ON o.id = i.sales_order_id JOIN products p ON p.id = i.product_id
                    WHERE o.organization_id = :org AND o.status = 'CONFIRMED' AND o.order_date BETWEEN :from AND :to GROUP BY p.id ORDER BY 3 DESC LIMIT 10""");
            case "sales_change_drivers" -> table(name, "Sales change by product: last full month vs the month before", List.of("Product", "Month before", "Last month", "Change"), p, chart(0, 3),
                    "Confirmed line totals per product for the two most recent complete months, largest decreases first. This shows where sales changed, not why customers behaved differently.", "/reports", """
                    SELECT p.name,
                      coalesce(sum(i.line_total) FILTER (WHERE o.order_date < (date_trunc('month', current_date) - interval '1 month')), 0),
                      coalesce(sum(i.line_total) FILTER (WHERE o.order_date >= (date_trunc('month', current_date) - interval '1 month')), 0),
                      coalesce(sum(i.line_total) FILTER (WHERE o.order_date >= (date_trunc('month', current_date) - interval '1 month')), 0)
                        - coalesce(sum(i.line_total) FILTER (WHERE o.order_date < (date_trunc('month', current_date) - interval '1 month')), 0)
                    FROM sales_order_items i JOIN sales_orders o ON o.id = i.sales_order_id JOIN products p ON p.id = i.product_id
                    WHERE o.organization_id = :org AND o.status = 'CONFIRMED'
                      AND o.order_date >= date_trunc('month', current_date) - interval '2 months' AND o.order_date < date_trunc('month', current_date)
                    GROUP BY p.id ORDER BY 4 LIMIT 10""");
            case "pending_purchase_orders" -> table(name, "Pending purchase orders", List.of("Order", "Supplier", "Status", "Total", "Expected"), p, null,
                    "Orders in draft, pending approval, approved or partially received status.", "/purchases", """
                    SELECT o.number, s.name, o.status, o.total, o.expected_date::text FROM purchase_orders o JOIN suppliers s ON s.id = o.supplier_id
                    WHERE o.organization_id = :org AND o.status IN ('DRAFT','PENDING_APPROVAL','APPROVED','PARTIALLY_RECEIVED') ORDER BY o.order_date DESC LIMIT 25""");
            case "search_documents" -> {
                String query = args.path("query").asText("");
                if (query.isBlank()) throw ApiException.bad("A search query is required");
                List<RagService.Hit> hits = rag.search(query, 5);
                yield new ToolResult(name, "Matching document passages", List.of("Document", "Passage"),
                        hits.stream().map(h -> List.<Object>of(h.filename(), h.content())).toList(), null,
                        "Closest passages by embedding similarity, restricted to this organization's documents.",
                        hits.stream().map(h -> Map.of("label", h.filename(), "href", "/documents/" + h.documentId())).distinct().toList());
            }
            default -> throw ApiException.bad("Unknown tool: " + name);
        };
    }

    private static Map<String, Object> chart(int x, int y) { return Map.of("type", "bar", "x", x, "y", y); }

    private static LocalDate date(JsonNode args, String field, LocalDate fallback) {
        String v = args.path(field).asText("");
        if (v.isBlank()) return fallback;
        try { return LocalDate.parse(v); } catch (DateTimeParseException e) { throw ApiException.bad("Invalid date for '" + field + "'"); }
    }

    private ToolResult table(String tool, String title, List<String> columns, MapSqlParameterSource p, Map<String, Object> chart, String calculation, String href, String sql) {
        List<List<Object>> rows = jdbc.query(sql, p, (rs, n) -> {
            List<Object> row = new ArrayList<>();
            for (int i = 1; i <= columns.size(); i++) row.add(rs.getObject(i));
            return row;
        });
        return new ToolResult(tool, title, columns, rows, chart, calculation, List.of(Map.of("label", "Open source records", "href", href)));
    }
}
