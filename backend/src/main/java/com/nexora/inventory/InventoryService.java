package com.nexora.inventory;

import com.nexora.common.*;
import com.nexora.events.DomainEvent;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class InventoryService {
    private final JdbcTemplate jdbc;
    private final SqlPages pages;
    private final AuditService audit;
    private final ApplicationEventPublisher events;

    /**
     * The single code path that changes stock. Must run inside the caller's transaction so the
     * stock change, its movement record and the triggering business change commit together.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void change(UUID productId, UUID warehouseId, int delta, String type, String reference, String note) {
        UUID org = TenantContext.orgId();
        if (delta == 0) throw ApiException.bad("Quantity change cannot be zero");
        List<Map<String, Object>> product = jdbc.queryForList("SELECT name, sku, min_stock FROM products WHERE id = ? AND organization_id = ?", productId, org);
        if (product.isEmpty()) throw ApiException.notFound("Product");
        if (jdbc.queryForObject("SELECT count(*) FROM warehouses WHERE id = ? AND organization_id = ?", Long.class, warehouseId, org) == 0) throw ApiException.notFound("Warehouse");
        jdbc.update("""
                INSERT INTO inventory(id, organization_id, product_id, warehouse_id) VALUES (gen_random_uuid(),?,?,?)
                ON CONFLICT (organization_id, product_id, warehouse_id) DO NOTHING""", org, productId, warehouseId);
        // Conditional update: the check and the write are one atomic statement, so concurrent sales cannot oversell.
        int updated = jdbc.update("""
                UPDATE inventory SET quantity = quantity + ?, updated_at = now()
                WHERE organization_id = ? AND product_id = ? AND warehouse_id = ? AND quantity + ? >= 0""", delta, org, productId, warehouseId, delta);
        if (updated == 0) throw ApiException.conflict("Insufficient stock for " + product.getFirst().get("name"));
        jdbc.update("""
                INSERT INTO stock_movements(id, organization_id, product_id, warehouse_id, type, quantity, reference, note, created_by)
                VALUES (gen_random_uuid(),?,?,?,?,?,?,?,?)""", org, productId, warehouseId, type, delta, reference, note, TenantContext.userId());
        long total = jdbc.queryForObject("SELECT coalesce(sum(quantity),0) FROM inventory WHERE organization_id = ? AND product_id = ?", Long.class, org, productId);
        int min = ((Number) product.getFirst().get("min_stock")).intValue();
        events.publishEvent(new DomainEvent(DomainEvent.Type.STOCK_CHANGED, org, Map.of(
                "productId", productId.toString(), "productName", product.getFirst().get("name"), "sku", product.getFirst().get("sku"),
                "quantity", total, "minStock", min, "belowMinimum", total < min, "warehouseId", warehouseId.toString())));
    }

    @Transactional
    public void adjust(UUID productId, UUID warehouseId, int delta, String note) {
        change(productId, warehouseId, delta, "ADJUSTMENT", null, note);
        audit.log("STOCK_ADJUSTED", "Product", productId, (delta > 0 ? "+" : "") + delta + " " + note);
    }

    @Transactional
    public void transfer(UUID productId, UUID from, UUID to, int quantity, String note) {
        if (from.equals(to)) throw ApiException.bad("Source and destination warehouses must differ");
        change(productId, from, -quantity, "TRANSFER_OUT", null, note);
        change(productId, to, quantity, "TRANSFER_IN", null, note);
        audit.log("STOCK_TRANSFERRED", "Product", productId, quantity + " units");
    }

    public PageResponse<Map<String, Object>> stock(String q, boolean lowOnly, int page, int size) {
        List<Object> params = new ArrayList<>(List.of(TenantContext.orgId(), TenantContext.orgId()));
        String from = """
                FROM products p LEFT JOIN (SELECT product_id, sum(quantity) AS qty FROM inventory WHERE organization_id = ? GROUP BY 1) i ON i.product_id = p.id
                WHERE p.organization_id = ? AND p.deleted_at IS NULL""";
        if (lowOnly) from += " AND coalesce(i.qty, 0) < p.min_stock";
        if (q != null && !q.isBlank()) {
            from += " AND (p.name ILIKE ? OR p.sku ILIKE ?)";
            params.add(SqlPages.like(q));
            params.add(SqlPages.like(q));
        }
        return pages.query("""
                p.id, p.sku, p.name, p.min_stock AS "minStock", coalesce(i.qty, 0) AS quantity,
                p.cost_price AS "costPrice", coalesce(i.qty, 0) * p.cost_price AS value""", from, "p.name, p.id", params, page, size);
    }

    public List<Map<String, Object>> byWarehouse(UUID productId) {
        return jdbc.queryForList("""
                SELECT w.id AS "warehouseId", w.name AS warehouse, i.quantity FROM inventory i JOIN warehouses w ON w.id = i.warehouse_id
                WHERE i.organization_id = ? AND i.product_id = ? ORDER BY w.name""", TenantContext.orgId(), productId);
    }

    public Map<String, Object> valuation() {
        return jdbc.queryForMap("""
                SELECT coalesce(sum(i.quantity), 0) AS units,
                  coalesce(sum(i.quantity * p.cost_price), 0) AS "costValue", coalesce(sum(i.quantity * p.sale_price), 0) AS "retailValue"
                FROM inventory i JOIN products p ON p.id = i.product_id WHERE i.organization_id = ? AND p.deleted_at IS NULL""", TenantContext.orgId());
    }

    public PageResponse<Map<String, Object>> movements(UUID productId, int page, int size) {
        List<Object> params = new ArrayList<>(List.of(TenantContext.orgId()));
        String from = """
                FROM stock_movements m JOIN products p ON p.id = m.product_id JOIN warehouses w ON w.id = m.warehouse_id
                LEFT JOIN users u ON u.id = m.created_by WHERE m.organization_id = ?""";
        if (productId != null) {
            from += " AND m.product_id = ?";
            params.add(productId);
        }
        return pages.query("""
                m.id, m.type, m.quantity, m.reference, m.note, m.created_at AS "createdAt", p.name AS product, p.sku, w.name AS warehouse, u.full_name AS "userName\"""",
                from, "m.created_at DESC, m.id", params, page, size);
    }
}
