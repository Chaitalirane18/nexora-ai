package com.nexora.analytics;

import com.nexora.common.TenantContext;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class DashboardService {
    private final JdbcTemplate jdbc;

    private BigDecimal money(String sql, Object... args) { return jdbc.queryForObject(sql, BigDecimal.class, args); }
    private long count(String sql, Object... args) { return jdbc.queryForObject(sql, Long.class, args); }

    private BigDecimal revenue(UUID org, LocalDate from, LocalDate to) {
        return money("SELECT coalesce(sum(subtotal - discount), 0) FROM sales_orders WHERE organization_id = ? AND status = 'CONFIRMED' AND order_date BETWEEN ? AND ?", org, from, to);
    }

    // One snapshot for all figures, so cards and charts agree with each other.
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Map<String, Object> dashboard(DateRange r) {
        UUID org = TenantContext.orgId();
        LocalDate from = r.from(), to = r.to();
        BigDecimal revenue = revenue(org, from, to);
        BigDecimal cogs = money("""
                SELECT coalesce(sum(i.quantity * i.unit_cost), 0) FROM sales_order_items i JOIN sales_orders o ON o.id = i.sales_order_id
                WHERE o.organization_id = ? AND o.status = 'CONFIRMED' AND o.order_date BETWEEN ? AND ?""", org, from, to);
        BigDecimal expenses = money("SELECT coalesce(sum(amount), 0) FROM expenses WHERE organization_id = ? AND expense_date BETWEEN ? AND ?", org, from, to);
        BigDecimal net = revenue.subtract(cogs).subtract(expenses);

        Map<String, Object> kpis = new LinkedHashMap<>();
        kpis.put("revenue", revenue);
        kpis.put("cogs", cogs);
        kpis.put("expenses", expenses);
        kpis.put("netProfit", net);
        kpis.put("pendingPayments", money("SELECT coalesce(sum(total - paid_amount), 0) FROM purchase_orders WHERE organization_id = ? AND status IN ('APPROVED','PARTIALLY_RECEIVED','RECEIVED')", org));
        kpis.put("outstandingInvoices", money("SELECT coalesce(sum(total - paid_amount), 0) FROM invoices WHERE organization_id = ? AND status IN ('UNPAID','PARTIALLY_PAID')", org));
        kpis.put("outstandingInvoiceCount", count("SELECT count(*) FROM invoices WHERE organization_id = ? AND status IN ('UNPAID','PARTIALLY_PAID')", org));
        kpis.put("customers", count("SELECT count(*) FROM customers WHERE organization_id = ? AND deleted_at IS NULL", org));
        kpis.put("products", count("SELECT count(*) FROM products WHERE organization_id = ? AND deleted_at IS NULL", org));
        kpis.put("lowStock", count("""
                SELECT count(*) FROM products p WHERE p.organization_id = ? AND p.deleted_at IS NULL
                AND coalesce((SELECT sum(quantity) FROM inventory i WHERE i.product_id = p.id), 0) < p.min_stock""", org));
        kpis.put("pendingPurchaseOrders", count("SELECT count(*) FROM purchase_orders WHERE organization_id = ? AND status IN ('DRAFT','PENDING_APPROVAL','APPROVED','PARTIALLY_RECEIVED')", org));

        List<Map<String, Object>> trends = jdbc.queryForList("""
                SELECT to_char(m, 'YYYY-MM') AS month,
                  coalesce((SELECT sum(subtotal - discount) FROM sales_orders WHERE organization_id = ? AND status = 'CONFIRMED' AND order_date BETWEEN ? AND ? AND date_trunc('month', order_date) = m), 0) AS sales,
                  coalesce((SELECT sum(subtotal) FROM purchase_orders WHERE organization_id = ? AND status NOT IN ('DRAFT','CANCELLED') AND order_date BETWEEN ? AND ? AND date_trunc('month', order_date) = m), 0) AS purchases,
                  coalesce((SELECT sum(amount) FROM expenses WHERE organization_id = ? AND expense_date BETWEEN ? AND ? AND date_trunc('month', expense_date) = m), 0) AS expenses
                FROM generate_series(date_trunc('month', ?::date), date_trunc('month', ?::date), interval '1 month') m ORDER BY m""",
                org, from, to, org, from, to, org, from, to, from, to);
        List<Map<String, Object>> categories = jdbc.queryForList("""
                SELECT coalesce(c.name, 'Uncategorised') AS category, sum(i.line_total) AS revenue
                FROM sales_order_items i JOIN sales_orders o ON o.id = i.sales_order_id JOIN products p ON p.id = i.product_id
                LEFT JOIN categories c ON c.id = p.category_id
                WHERE o.organization_id = ? AND o.status = 'CONFIRMED' AND o.order_date BETWEEN ? AND ? GROUP BY 1 ORDER BY 2 DESC""", org, from, to);
        List<Map<String, Object>> recent = jdbc.queryForList("""
                SELECT p.id, p.direction, p.amount, p.method, p.payment_date::text AS "date", coalesce(i.number, po.number) AS reference, coalesce(c.name, s.name) AS party
                FROM payments p LEFT JOIN invoices i ON i.id = p.invoice_id LEFT JOIN customers c ON c.id = i.customer_id
                LEFT JOIN purchase_orders po ON po.id = p.purchase_order_id LEFT JOIN suppliers s ON s.id = po.supplier_id
                WHERE p.organization_id = ? AND p.payment_date BETWEEN ? AND ? ORDER BY p.payment_date DESC, p.created_at DESC LIMIT 8""", org, from, to);

        LocalDate today = LocalDate.now(), thisStart = today.withDayOfMonth(1), lastStart = thisStart.minusMonths(1);
        Map<String, Object> comparison = Map.of("currentMonth", revenue(org, thisStart, today),
                "previousMonthToDate", revenue(org, lastStart, today.minusMonths(1)), "previousMonth", revenue(org, lastStart, thisStart.minusDays(1)));

        Map<String, Object> indicators = new LinkedHashMap<>();
        indicators.put("grossMargin", pct(revenue.subtract(cogs), revenue));
        indicators.put("netMargin", pct(net, revenue));
        long orders = count("SELECT count(*) FROM sales_orders WHERE organization_id = ? AND status = 'CONFIRMED' AND order_date BETWEEN ? AND ?", org, from, to);
        indicators.put("orders", orders);
        indicators.put("averageOrderValue", orders == 0 ? BigDecimal.ZERO : revenue.divide(BigDecimal.valueOf(orders), 2, RoundingMode.HALF_UP));
        indicators.put("collectionRate", pct(money("SELECT coalesce(sum(paid_amount), 0) FROM invoices WHERE organization_id = ? AND status <> 'VOID' AND issue_date BETWEEN ? AND ?", org, from, to),
                money("SELECT coalesce(sum(total), 0) FROM invoices WHERE organization_id = ? AND status <> 'VOID' AND issue_date BETWEEN ? AND ?", org, from, to)));

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("from", from.toString());
        out.put("to", to.toString());
        out.put("kpis", kpis);
        out.put("trends", trends);
        out.put("revenueByCategory", categories);
        out.put("recentTransactions", recent);
        out.put("comparison", comparison);
        out.put("indicators", indicators);
        return out;
    }

    private BigDecimal pct(BigDecimal part, BigDecimal whole) {
        return whole.signum() == 0 ? null : part.multiply(BigDecimal.valueOf(100)).divide(whole, 1, RoundingMode.HALF_UP);
    }
}
