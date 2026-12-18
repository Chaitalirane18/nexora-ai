package com.nexora.analytics;

import com.nexora.common.ApiException;
import com.nexora.common.TenantContext;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ReportService {
    public record Report(String type, String title, List<String> columns, List<List<Object>> rows) {}
    private record Def(String title, List<String> columns, String sql) {}

    private static final Map<String, Def> DEFS = Map.of(
        "sales", new Def("Sales report", List.of("Order", "Date", "Customer", "Status", "Subtotal", "Discount", "Tax", "Total"), """
            SELECT o.number, o.order_date::text, c.name, o.status, o.subtotal, o.discount, o.tax_amount, o.total
            FROM sales_orders o JOIN customers c ON c.id = o.customer_id
            WHERE o.organization_id = :org AND o.order_date BETWEEN :from AND :to ORDER BY o.order_date DESC"""),
        "purchases", new Def("Purchase report", List.of("Order", "Date", "Supplier", "Status", "Subtotal", "Tax", "Total", "Paid"), """
            SELECT o.number, o.order_date::text, s.name, o.status, o.subtotal, o.tax_amount, o.total, o.paid_amount
            FROM purchase_orders o JOIN suppliers s ON s.id = o.supplier_id
            WHERE o.organization_id = :org AND o.order_date BETWEEN :from AND :to ORDER BY o.order_date DESC"""),
        "inventory", new Def("Inventory report", List.of("SKU", "Product", "Category", "Quantity", "Minimum", "Cost value", "Retail value"), """
            SELECT p.sku, p.name, coalesce(c.name, '-'), coalesce(sum(i.quantity), 0), p.min_stock,
                   coalesce(sum(i.quantity), 0) * p.cost_price, coalesce(sum(i.quantity), 0) * p.sale_price
            FROM products p LEFT JOIN inventory i ON i.product_id = p.id LEFT JOIN categories c ON c.id = p.category_id
            WHERE p.organization_id = :org AND p.deleted_at IS NULL GROUP BY p.id, c.name ORDER BY p.name"""),
        "payments", new Def("Payments report", List.of("Date", "Direction", "Document", "Party", "Method", "Amount"), """
            SELECT p.payment_date::text, p.direction, coalesce(i.number, po.number), coalesce(c.name, s.name), p.method, p.amount
            FROM payments p LEFT JOIN invoices i ON i.id = p.invoice_id LEFT JOIN customers c ON c.id = i.customer_id
            LEFT JOIN purchase_orders po ON po.id = p.purchase_order_id LEFT JOIN suppliers s ON s.id = po.supplier_id
            WHERE p.organization_id = :org AND p.payment_date BETWEEN :from AND :to ORDER BY p.payment_date DESC"""),
        "customers", new Def("Customer performance", List.of("Customer", "Orders", "Revenue", "Average order", "Outstanding"), """
            SELECT c.name, count(o.id), coalesce(sum(o.subtotal - o.discount), 0), coalesce(round(avg(o.subtotal - o.discount), 2), 0),
              coalesce((SELECT sum(total - paid_amount) FROM invoices WHERE customer_id = c.id AND status <> 'VOID'), 0)
            FROM customers c LEFT JOIN sales_orders o ON o.customer_id = c.id AND o.status = 'CONFIRMED' AND o.order_date BETWEEN :from AND :to
            WHERE c.organization_id = :org AND c.deleted_at IS NULL GROUP BY c.id ORDER BY 3 DESC"""),
        "suppliers", new Def("Supplier performance", List.of("Supplier", "Orders", "Purchase volume", "Received", "Outstanding"), """
            SELECT s.name, count(o.id), coalesce(sum(o.total), 0), count(o.id) FILTER (WHERE o.status = 'RECEIVED'), coalesce(sum(o.total - o.paid_amount), 0)
            FROM suppliers s LEFT JOIN purchase_orders o ON o.supplier_id = s.id AND o.status NOT IN ('DRAFT','CANCELLED') AND o.order_date BETWEEN :from AND :to
            WHERE s.organization_id = :org AND s.deleted_at IS NULL GROUP BY s.id ORDER BY 3 DESC"""),
        "profitability", new Def("Business profitability", List.of("Month", "Revenue", "Cost of goods", "Expenses", "Net profit"), """
            WITH months AS (SELECT generate_series(date_trunc('month', cast(:from AS date)), date_trunc('month', cast(:to AS date)), interval '1 month') AS m),
            sales AS (SELECT date_trunc('month', order_date) AS m, sum(subtotal - discount) AS v FROM sales_orders
                      WHERE organization_id = :org AND status = 'CONFIRMED' AND order_date BETWEEN :from AND :to GROUP BY 1),
            cogs AS (SELECT date_trunc('month', o.order_date) AS m, sum(i.quantity * i.unit_cost) AS v FROM sales_order_items i JOIN sales_orders o ON o.id = i.sales_order_id
                     WHERE o.organization_id = :org AND o.status = 'CONFIRMED' AND o.order_date BETWEEN :from AND :to GROUP BY 1),
            exp AS (SELECT date_trunc('month', expense_date) AS m, sum(amount) AS v FROM expenses
                    WHERE organization_id = :org AND expense_date BETWEEN :from AND :to GROUP BY 1)
            SELECT to_char(months.m, 'YYYY-MM'), coalesce(sales.v, 0), coalesce(cogs.v, 0), coalesce(exp.v, 0),
                   coalesce(sales.v, 0) - coalesce(cogs.v, 0) - coalesce(exp.v, 0)
            FROM months LEFT JOIN sales ON sales.m = months.m LEFT JOIN cogs ON cogs.m = months.m LEFT JOIN exp ON exp.m = months.m ORDER BY months.m"""));

    private final NamedParameterJdbcTemplate jdbc;

    public Report run(String type, DateRange range, String q) {
        Def def = DEFS.get(type);
        if (def == null) throw ApiException.notFound("Report");
        var params = new MapSqlParameterSource("org", TenantContext.orgId()).addValue("from", range.from()).addValue("to", range.to());
        int width = def.columns().size();
        List<List<Object>> rows = jdbc.query(def.sql(), params, (rs, n) -> {
            List<Object> row = new ArrayList<>(width);
            for (int i = 1; i <= width; i++) row.add(rs.getObject(i));
            return row;
        });
        if (q != null && !q.isBlank()) {
            String needle = q.trim().toLowerCase(Locale.ROOT);
            rows = rows.stream().filter(r -> r.stream().anyMatch(v -> v instanceof String s && s.toLowerCase(Locale.ROOT).contains(needle))).toList();
        }
        return new Report(type, def.title(), def.columns(), rows);
    }
}
