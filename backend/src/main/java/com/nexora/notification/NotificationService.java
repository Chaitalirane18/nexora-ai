package com.nexora.notification;

import com.nexora.common.*;
import com.nexora.events.DomainEvent;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
@RequiredArgsConstructor
public class NotificationService {
    private final JdbcTemplate jdbc;
    private final SqlPages pages;
    private final NotificationSocket socket;

    public void notifyPermission(UUID org, String permission, String type, String title, String body, String link) {
        send(org, jdbc.queryForList("""
                SELECT ur.user_id FROM user_roles ur JOIN role_permissions rp ON rp.role_id = ur.role_id
                WHERE ur.organization_id = ? AND ur.active AND rp.permission_code = ?""", UUID.class, org, permission), type, title, body, link);
    }

    public void notifyRole(UUID org, String role, String type, String title, String body, String link) {
        send(org, jdbc.queryForList("""
                SELECT ur.user_id FROM user_roles ur JOIN roles r ON r.id = ur.role_id
                WHERE ur.organization_id = ? AND ur.active AND r.name = ?""", UUID.class, org, role), type, title, body, link);
    }

    private void send(UUID org, List<UUID> users, String type, String title, String body, String link) {
        for (UUID user : users) {
            jdbc.update("INSERT INTO notifications(id, organization_id, user_id, type, title, body, link) VALUES (gen_random_uuid(),?,?,?,?,?,?)",
                    org, user, type, cut(title, 200), cut(body, 1000), link);
        }
        Runnable push = () -> users.forEach(u -> socket.push(org, u, Map.of("type", type, "title", title, "body", body)));
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() { push.run(); }
            });
        } else push.run();
    }

    private static String cut(String s, int max) { return s.length() <= max ? s : s.substring(0, max); }

    @TransactionalEventListener(fallbackExecution = true)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void on(DomainEvent e) {
        Map<String, Object> c = e.context();
        switch (e.type()) {
            case STOCK_CHANGED -> {
                if (!Boolean.TRUE.equals(c.get("belowMinimum"))) return;
                String link = "/inventory?lowStock=true&q=" + c.get("sku");
                Long recent = jdbc.queryForObject("SELECT count(*) FROM notifications WHERE organization_id = ? AND type = 'LOW_STOCK' AND link = ? AND created_at > now() - interval '12 hours'", Long.class, e.orgId(), link);
                if (recent == 0) notifyPermission(e.orgId(), "INVENTORY_WRITE", "LOW_STOCK", "Low stock: " + c.get("productName"),
                        c.get("quantity") + " units left (minimum " + c.get("minStock") + ").", link);
            }
            case PURCHASE_ORDER_SUBMITTED -> notifyPermission(e.orgId(), "PURCHASE_APPROVE", "PURCHASE_APPROVAL", "Purchase order " + c.get("number") + " needs approval",
                    "Order for " + c.get("supplier") + ", total " + c.get("total") + ".", "/purchases/" + c.get("orderId"));
            default -> { }
        }
    }

    /** Once a day: one reminder per organization that has overdue invoices. */
    @Scheduled(cron = "${nexora.reminder-cron:0 0 8 * * *}")
    @Transactional
    public void paymentReminders() {
        jdbc.query("""
                SELECT organization_id, count(*), sum(total - paid_amount) FROM invoices
                WHERE status IN ('UNPAID','PARTIALLY_PAID') AND due_date < current_date GROUP BY organization_id""", rs -> {
            UUID org = rs.getObject(1, UUID.class);
            Long today = jdbc.queryForObject("SELECT count(*) FROM notifications WHERE organization_id = ? AND type = 'PAYMENT_REMINDER' AND created_at::date = current_date", Long.class, org);
            if (today == 0) notifyPermission(org, "PAYMENT_READ", "PAYMENT_REMINDER", rs.getLong(2) + " overdue invoice(s)",
                    "Total overdue balance: " + rs.getBigDecimal(3) + ".", "/invoices?outstanding=true");
        });
    }

    public PageResponse<Map<String, Object>> list(boolean unreadOnly, int page, int size) {
        String from = "FROM notifications WHERE organization_id = ? AND user_id = ?" + (unreadOnly ? " AND read_at IS NULL" : "");
        return pages.query("id, type, title, body, link, read_at IS NOT NULL AS read, created_at AS \"createdAt\"", from, "created_at DESC, id",
                List.of(TenantContext.orgId(), TenantContext.userId()), page, size);
    }

    public long unreadCount() {
        return jdbc.queryForObject("SELECT count(*) FROM notifications WHERE organization_id = ? AND user_id = ? AND read_at IS NULL", Long.class, TenantContext.orgId(), TenantContext.userId());
    }

    public void markRead(UUID id, boolean read) {
        if (jdbc.update("UPDATE notifications SET read_at = CASE WHEN ? THEN now() END WHERE id = ? AND organization_id = ? AND user_id = ?", read, id, TenantContext.orgId(), TenantContext.userId()) == 0)
            throw ApiException.notFound("Notification");
    }

    public void markAllRead() {
        jdbc.update("UPDATE notifications SET read_at = now() WHERE organization_id = ? AND user_id = ? AND read_at IS NULL", TenantContext.orgId(), TenantContext.userId());
    }
}
