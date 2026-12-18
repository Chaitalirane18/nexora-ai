package com.nexora.workflow;

import com.nexora.ai.AiProvider;
import com.nexora.common.*;
import com.nexora.notification.NotificationService;
import com.nexora.purchase.PurchaseDtos;
import com.nexora.purchase.PurchaseService;
import com.nexora.workflow.WorkflowDtos.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Database-backed workflow runner. Executions are claimed with FOR UPDATE SKIP LOCKED, so several backend
 * instances can poll safely. Each node's side effects and the advance to the next node commit in one transaction.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WorkflowEngine {
    static final int MAX_ATTEMPTS = 3;
    private record Claim(UUID id, UUID orgId, UUID workflowId) {}

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final WorkflowService workflows;
    private final NotificationService notifications;
    private final PurchaseService purchases;
    private final AuditService audit;
    private final AiProvider ai;

    @Scheduled(fixedDelayString = "${nexora.workflow.poll-ms:2000}")
    public void poll() {
        jdbc.update("UPDATE workflow_executions SET status = 'PENDING' WHERE status = 'RUNNING' AND updated_at < now() - interval '10 minutes'");
        List<Claim> claims = jdbc.query("""
                UPDATE workflow_executions SET status = 'RUNNING', updated_at = now() WHERE id IN (
                  SELECT id FROM workflow_executions WHERE status IN ('PENDING','WAITING_DELAY') AND next_run_at <= now()
                  ORDER BY next_run_at LIMIT 10 FOR UPDATE SKIP LOCKED)
                RETURNING id, organization_id, workflow_id""",
                (rs, i) -> new Claim(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class)));
        claims.forEach(this::run);
    }

    private void run(Claim claim) {
        UUID approver = jdbc.query("SELECT approved_by FROM workflows WHERE id = ? AND status = 'ACTIVE'", (rs, i) -> rs.getObject(1, UUID.class), claim.workflowId()).stream().findFirst().orElse(null);
        if (approver == null) {
            jdbc.update("UPDATE workflow_executions SET status = 'FAILED', error = 'Workflow is no longer active and approved', updated_at = now() WHERE id = ?", claim.id());
            return;
        }
        // Actions run on behalf of the person who approved the workflow, inside its organization only.
        TenantContext.callAs(new TenantContext.Ctx(approver, claim.orgId(), "WORKFLOW", Set.of()), () -> {
            try {
                Workflow w = workflows.get(claim.workflowId());
                while (Boolean.TRUE.equals(tx.execute(s -> step(claim, w)))) { /* continue to the next node */ }
            } catch (RuntimeException e) {
                fail(claim, e);
            }
            return null;
        });
    }

    /** Executes one node. Returns true if the execution should continue immediately. */
    private boolean step(Claim claim, Workflow w) {
        Map<String, Object> row = jdbc.queryForMap("SELECT current_node, context::text AS context FROM workflow_executions WHERE id = ? FOR UPDATE", claim.id());
        Map<String, Object> ctx = workflows.readMap((String) row.get("context"));
        String key = (String) row.get("current_node");
        Node node = w.nodes().stream().filter(n -> key == null ? "TRIGGER".equals(n.type()) : n.key().equals(key)).findFirst()
                .orElseThrow(() -> new IllegalStateException("Workflow node '" + key + "' no longer exists"));
        Map<String, Object> c = node.config();
        String branch = null;
        String message;
        switch (node.type()) {
            case "TRIGGER" -> message = "Triggered by " + c.get("event");
            case "CONDITION" -> {
                boolean result = evaluate(ctx.get(c.get("field").toString()), c.get("operator").toString(), c.get("value"));
                branch = String.valueOf(result);
                message = c.get("field") + " " + c.get("operator") + " " + c.get("value") + " -> " + result;
            }
            case "NOTIFICATION" -> {
                String text = render(c.get("message").toString(), ctx);
                notifications.notifyRole(claim.orgId(), c.get("role").toString(), "WORKFLOW", w.name(), text, "/workflows/" + w.id());
                message = "Notified " + c.get("role") + ": " + text;
            }
            case "ACTION" -> message = createDraftPurchaseOrder(ctx);
            case "AI_ANALYSIS" -> message = ai.mock()
                    ? "Demo mode: no language model is configured, so no AI analysis was generated."
                    : ai.complete("You analyse business events. Reply in at most three sentences.", c.get("prompt") + "\n\nEvent data: " + workflows.write(ctx));
            case "DELAY" -> {
                int minutes = ((Number) c.get("minutes")).intValue();
                jdbc.update("UPDATE workflow_executions SET status = 'WAITING_DELAY', current_node = ?, attempts = 0, next_run_at = now() + make_interval(mins => ?), updated_at = now() WHERE id = ?", next(w, node, null), minutes, claim.id());
                append(claim.id(), node, "Waiting " + minutes + " minute(s)");
                return false;
            }
            case "APPROVAL" -> {
                jdbc.update("UPDATE workflow_executions SET status = 'WAITING_APPROVAL', current_node = ?, attempts = 0, updated_at = now() WHERE id = ?", node.key(), claim.id());
                append(claim.id(), node, "Waiting for approval");
                notifications.notifyPermission(claim.orgId(), "WORKFLOW_APPROVE", "PENDING_TASK", "Approval needed: " + w.name(),
                        render(String.valueOf(c.getOrDefault("message", "A workflow step is waiting for your approval.")), ctx), "/workflows/" + w.id());
                return false;
            }
            case "END" -> {
                jdbc.update("UPDATE workflow_executions SET status = 'COMPLETED', current_node = ?, error = NULL, updated_at = now() WHERE id = ?", node.key(), claim.id());
                append(claim.id(), node, "Completed");
                audit.log("WORKFLOW_EXECUTION_COMPLETED", "WorkflowExecution", claim.id(), w.name());
                return false;
            }
            default -> throw new IllegalStateException("Unknown node type " + node.type());
        }
        append(claim.id(), node, message);
        jdbc.update("UPDATE workflow_executions SET current_node = ?, attempts = 0, updated_at = now() WHERE id = ?", next(w, node, branch), claim.id());
        return true;
    }

    private String next(Workflow w, Node node, String branch) {
        return w.edges().stream().filter(e -> e.source().equals(node.key()) && (branch == null || branch.equals(e.branch())))
                .map(Edge::target).findFirst().orElseThrow(() -> new IllegalStateException("Node '" + node.key() + "' has no outgoing connection"));
    }

    private void append(UUID id, Node node, String message) {
        jdbc.update("UPDATE workflow_executions SET log = log || ?::jsonb WHERE id = ?",
                workflows.write(List.of(Map.of("at", Instant.now().toString(), "node", node.key(), "type", node.type(), "message", message))), id);
    }

    private String createDraftPurchaseOrder(Map<String, Object> ctx) {
        if (ctx.get("productId") == null) throw new IllegalStateException("This action needs a product in the event context");
        UUID org = TenantContext.orgId(), productId = UUID.fromString(ctx.get("productId").toString());
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT p.name, p.supplier_id, p.min_stock, p.cost_price, coalesce((SELECT sum(quantity) FROM inventory WHERE product_id = p.id), 0) AS qty
                FROM products p JOIN suppliers s ON s.id = p.supplier_id AND s.deleted_at IS NULL
                WHERE p.id = ? AND p.organization_id = ? AND p.deleted_at IS NULL""", productId, org);
        if (rows.isEmpty()) throw new IllegalStateException("The product does not exist or has no supplier assigned");
        Long open = jdbc.queryForObject("""
                SELECT count(*) FROM purchase_order_items i JOIN purchase_orders o ON o.id = i.purchase_order_id
                WHERE i.organization_id = ? AND i.product_id = ? AND o.status = 'DRAFT'""", Long.class, org, productId);
        if (open > 0) return "Skipped: a draft purchase order for this product already exists";
        Map<String, Object> p = rows.getFirst();
        int qty = Math.max(1, 2 * ((Number) p.get("min_stock")).intValue() - ((Number) p.get("qty")).intValue());
        UUID warehouse = ctx.get("warehouseId") != null ? UUID.fromString(ctx.get("warehouseId").toString())
                : jdbc.queryForObject("SELECT id FROM warehouses WHERE organization_id = ? ORDER BY created_at LIMIT 1", UUID.class, org);
        var po = purchases.save(null, new PurchaseDtos.OrderRequest((UUID) p.get("supplier_id"), warehouse, LocalDate.now(), null, BigDecimal.ZERO,
                "Created automatically by a workflow. Review before submitting.", List.of(new PurchaseDtos.Line(productId, qty, (BigDecimal) p.get("cost_price")))));
        return "Created draft purchase order " + po.number() + " for " + qty + " x " + p.get("name");
    }

    static boolean evaluate(Object actual, String operator, Object expected) {
        if (actual == null) throw new IllegalStateException("The condition field is not present in the event data");
        int cmp;
        try {
            cmp = new BigDecimal(actual.toString()).compareTo(new BigDecimal(expected.toString()));
        } catch (NumberFormatException e) {
            cmp = actual.toString().compareToIgnoreCase(expected.toString());
        }
        return switch (operator) {
            case "eq" -> cmp == 0;
            case "neq" -> cmp != 0;
            case "gt" -> cmp > 0;
            case "gte" -> cmp >= 0;
            case "lt" -> cmp < 0;
            case "lte" -> cmp <= 0;
            default -> throw new IllegalStateException("Unknown operator " + operator);
        };
    }

    static String render(String template, Map<String, Object> ctx) {
        String out = template;
        for (var e : ctx.entrySet()) out = out.replace("{{" + e.getKey() + "}}", String.valueOf(e.getValue()));
        return out;
    }

    private void fail(Claim claim, RuntimeException e) {
        String error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        String msg = error.length() > 1000 ? error.substring(0, 1000) : error;
        log.warn("Workflow execution {} failed: {}", claim.id(), msg);
        tx.executeWithoutResult(s -> {
            int attempts = jdbc.queryForObject("UPDATE workflow_executions SET attempts = attempts + 1, error = ?, updated_at = now() WHERE id = ? RETURNING attempts", Integer.class, msg, claim.id());
            if (attempts < MAX_ATTEMPTS) {
                jdbc.update("UPDATE workflow_executions SET status = 'PENDING', next_run_at = now() + make_interval(secs => ?) WHERE id = ?", 5.0 * (1 << attempts), claim.id());
            } else {
                jdbc.update("UPDATE workflow_executions SET status = 'FAILED' WHERE id = ?", claim.id());
                notifications.notifyPermission(claim.orgId(), "WORKFLOW_WRITE", "WORKFLOW_FAILURE", "A workflow run failed", msg, "/workflows/" + claim.workflowId());
                audit.log("WORKFLOW_EXECUTION_FAILED", "WorkflowExecution", claim.id(), msg);
            }
        });
    }
}
