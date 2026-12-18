package com.nexora.finance;

import com.nexora.common.*;
import com.nexora.finance.FinanceController.ExpenseRequest;
import com.nexora.finance.FinanceController.PaymentRequest;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class FinanceService {
    private final JdbcTemplate jdbc;
    private final SqlPages pages;
    private final AuditService audit;

    @Transactional
    public UUID recordPayment(PaymentRequest r) {
        UUID org = TenantContext.orgId();
        if ((r.invoiceId() == null) == (r.purchaseOrderId() == null)) throw ApiException.bad("Provide either an invoice or a purchase order");
        boolean incoming = r.invoiceId() != null;
        UUID target = incoming ? r.invoiceId() : r.purchaseOrderId();
        String table = incoming ? "invoices" : "purchase_orders";
        // Row lock: concurrent partial payments against the same balance are serialised.
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT status, total, paid_amount FROM " + table + " WHERE id = ? AND organization_id = ? FOR UPDATE", target, org);
        if (rows.isEmpty()) throw ApiException.notFound(incoming ? "Invoice" : "Purchase order");
        String status = (String) rows.getFirst().get("status");
        if (incoming ? "VOID".equals(status) : Set.of("DRAFT", "PENDING_APPROVAL", "CANCELLED").contains(status))
            throw ApiException.conflict("Payments cannot be recorded while the status is " + status);
        BigDecimal total = (BigDecimal) rows.getFirst().get("total"), paid = ((BigDecimal) rows.getFirst().get("paid_amount")).add(r.amount());
        if (paid.compareTo(total) > 0) throw ApiException.conflict("Payment exceeds the outstanding balance");
        if (incoming) jdbc.update("UPDATE invoices SET paid_amount = ?, status = ?, updated_at = now() WHERE id = ?", paid, paid.compareTo(total) == 0 ? "PAID" : "PARTIALLY_PAID", target);
        else jdbc.update("UPDATE purchase_orders SET paid_amount = ?, updated_at = now() WHERE id = ?", paid, target);
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO payments(id, organization_id, direction, invoice_id, purchase_order_id, amount, method, reference, payment_date, notes)
                VALUES (?,?,?,?,?,?,?,?,?,?)""", id, org, incoming ? "INCOMING" : "OUTGOING", r.invoiceId(), r.purchaseOrderId(), r.amount(), r.method(), r.reference(), r.paymentDate(), r.notes());
        audit.log("PAYMENT_RECORDED", "Payment", id, r.amount().toPlainString());
        return id;
    }

    public PageResponse<Map<String, Object>> payments(String direction, LocalDate from, LocalDate to, int page, int size) {
        List<Object> params = new ArrayList<>(List.of(TenantContext.orgId()));
        StringBuilder sql = new StringBuilder("""
                FROM payments p LEFT JOIN invoices i ON i.id = p.invoice_id LEFT JOIN customers c ON c.id = i.customer_id
                LEFT JOIN purchase_orders po ON po.id = p.purchase_order_id LEFT JOIN suppliers s ON s.id = po.supplier_id
                WHERE p.organization_id = ?""");
        if (direction != null && !direction.isBlank()) { sql.append(" AND p.direction = ?"); params.add(direction); }
        if (from != null) { sql.append(" AND p.payment_date >= ?"); params.add(from); }
        if (to != null) { sql.append(" AND p.payment_date <= ?"); params.add(to); }
        return pages.query("""
                p.id, p.direction, p.amount, p.method, p.reference, p.payment_date::text AS "paymentDate",
                coalesce(i.number, po.number) AS "documentNumber", coalesce(c.name, s.name) AS party""",
                sql.toString(), "p.payment_date DESC, p.created_at DESC", params, page, size);
    }

    public PageResponse<Map<String, Object>> expenses(String q, LocalDate from, LocalDate to, int page, int size) {
        List<Object> params = new ArrayList<>(List.of(TenantContext.orgId()));
        StringBuilder sql = new StringBuilder(" FROM expenses e WHERE e.organization_id = ?");
        if (q != null && !q.isBlank()) { sql.append(" AND (e.description ILIKE ? OR e.category ILIKE ? OR e.reference ILIKE ?)"); for (int i = 0; i < 3; i++) params.add(SqlPages.like(q)); }
        if (from != null) { sql.append(" AND e.expense_date >= ?"); params.add(from); }
        if (to != null) { sql.append(" AND e.expense_date <= ?"); params.add(to); }
        return pages.query("""
                e.id, e.category, e.description, e.amount, e.expense_date::text AS "expenseDate", e.reference""",
                sql.toString(), "e.expense_date DESC, e.created_at DESC", params, page, size);
    }

    @Transactional
    public UUID saveExpense(UUID id, ExpenseRequest r, UUID documentId) {
        UUID org = TenantContext.orgId();
        if (id == null) {
            id = UUID.randomUUID();
            jdbc.update("INSERT INTO expenses(id, organization_id, category, description, amount, expense_date, reference, document_id) VALUES (?,?,?,?,?,?,?,?)",
                    id, org, r.category(), r.description(), r.amount(), r.expenseDate(), r.reference(), documentId);
            audit.log("EXPENSE_CREATED", "Expense", id, r.description());
        } else {
            if (jdbc.update("UPDATE expenses SET category = ?, description = ?, amount = ?, expense_date = ?, reference = ?, updated_at = now() WHERE id = ? AND organization_id = ?",
                    r.category(), r.description(), r.amount(), r.expenseDate(), r.reference(), id, org) == 0) throw ApiException.notFound("Expense");
            audit.log("EXPENSE_UPDATED", "Expense", id, r.description());
        }
        return id;
    }

    @Transactional
    public void deleteExpense(UUID id) {
        if (jdbc.update("DELETE FROM expenses WHERE id = ? AND organization_id = ?", id, TenantContext.orgId()) == 0) throw ApiException.notFound("Expense");
        audit.log("EXPENSE_DELETED", "Expense", id, null);
    }
}
