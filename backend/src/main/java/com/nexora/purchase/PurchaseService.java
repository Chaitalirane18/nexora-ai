package com.nexora.purchase;

import com.nexora.catalog.ProductRepository;
import com.nexora.catalog.WarehouseRepository;
import com.nexora.common.*;
import com.nexora.crm.SupplierRepository;
import com.nexora.events.DomainEvent;
import com.nexora.inventory.InventoryService;
import com.nexora.purchase.PurchaseDtos.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class PurchaseService {
    private final PurchaseOrderRepository orders;
    private final SupplierRepository suppliers;
    private final ProductRepository products;
    private final WarehouseRepository warehouses;
    private final InventoryService inventory;
    private final Numbering numbering;
    private final AuditService audit;
    private final SqlPages pages;
    private final JdbcTemplate jdbc;
    private final ApplicationEventPublisher events;

    public PageResponse<Map<String, Object>> list(String q, String status, LocalDate from, LocalDate to, int page, int size) {
        List<Object> params = new ArrayList<>(List.of(TenantContext.orgId()));
        StringBuilder sql = new StringBuilder(" FROM purchase_orders o JOIN suppliers s ON s.id = o.supplier_id WHERE o.organization_id = ?");
        if (q != null && !q.isBlank()) { sql.append(" AND (o.number ILIKE ? OR s.name ILIKE ?)"); params.add(SqlPages.like(q)); params.add(SqlPages.like(q)); }
        if (status != null && !status.isBlank()) { sql.append(" AND o.status = ?"); params.add(status); }
        if (from != null) { sql.append(" AND o.order_date >= ?"); params.add(from); }
        if (to != null) { sql.append(" AND o.order_date <= ?"); params.add(to); }
        return pages.query("""
                o.id, o.number, o.status, o.order_date::text AS "orderDate", o.expected_date::text AS "expectedDate", o.total,
                o.total - o.paid_amount AS outstanding, s.name AS supplier""", sql.toString(), "o.order_date DESC, o.number DESC", params, page, size);
    }

    private OrderResponse toResponse(PurchaseOrder o) {
        BigDecimal paid = jdbc.queryForObject("SELECT paid_amount FROM purchase_orders WHERE id = ? AND organization_id = ?", BigDecimal.class, o.getId(), TenantContext.orgId());
        return new OrderResponse(o.getId(), o.getNumber(), o.getStatus(), o.getSupplier().getId(), o.getSupplier().getName(),
                o.getWarehouse().getId(), o.getWarehouse().getName(), o.getOrderDate(), o.getExpectedDate(), o.getTaxRate(),
                o.getSubtotal(), o.getTaxAmount(), o.getTotal(), paid, o.getNotes(),
                o.getItems().stream().map(i -> new ItemResponse(i.getId(), i.getProduct().getId(), i.getProduct().getName(), i.getProduct().getSku(), i.getQuantity(), i.getReceivedQuantity(), i.getUnitCost(), i.getLineTotal())).toList());
    }

    @Transactional(readOnly = true)
    public OrderResponse get(UUID id) {
        return toResponse(orders.findById(id).orElseThrow(() -> ApiException.notFound("Purchase order")));
    }

    private PurchaseOrder locked(UUID id) {
        return orders.findForUpdate(id).orElseThrow(() -> ApiException.notFound("Purchase order"));
    }

    @Transactional
    public OrderResponse save(UUID id, OrderRequest r) {
        PurchaseOrder o = id == null ? new PurchaseOrder() : locked(id);
        if (!"DRAFT".equals(o.getStatus())) throw ApiException.conflict("Only draft purchase orders can be edited");
        if (r.expectedDate() != null && r.expectedDate().isBefore(r.orderDate())) throw ApiException.bad("Expected date cannot be before the order date");
        o.setSupplier(suppliers.findByIdAndDeletedAtIsNull(r.supplierId()).orElseThrow(() -> ApiException.notFound("Supplier")));
        o.setWarehouse(warehouses.findById(r.warehouseId()).orElseThrow(() -> ApiException.notFound("Warehouse")));
        o.setOrderDate(r.orderDate());
        o.setExpectedDate(r.expectedDate());
        o.setNotes(r.notes());
        o.setTaxRate(r.taxRate());
        o.getItems().clear();
        BigDecimal subtotal = BigDecimal.ZERO;
        for (Line line : r.items()) {
            PurchaseOrderItem item = new PurchaseOrderItem();
            item.setOrder(o);
            item.setProduct(products.findByIdAndDeletedAtIsNull(line.productId()).orElseThrow(() -> ApiException.notFound("Product")));
            item.setQuantity(line.quantity());
            item.setUnitCost(line.unitCost() != null ? line.unitCost() : item.getProduct().getCostPrice());
            item.setLineTotal(item.getUnitCost().multiply(BigDecimal.valueOf(line.quantity())));
            subtotal = subtotal.add(item.getLineTotal());
            o.getItems().add(item);
        }
        BigDecimal tax = subtotal.multiply(r.taxRate()).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        o.setSubtotal(subtotal);
        o.setTaxAmount(tax);
        o.setTotal(subtotal.add(tax));
        if (id == null) o.setNumber(numbering.next("PO"));
        o = orders.saveAndFlush(o);
        audit.log(id == null ? "PURCHASE_ORDER_CREATED" : "PURCHASE_ORDER_UPDATED", "PurchaseOrder", o.getId(), o.getNumber());
        return toResponse(o);
    }

    private OrderResponse transition(UUID id, Set<String> from, String to, String error) {
        PurchaseOrder o = locked(id);
        if (!from.contains(o.getStatus())) throw ApiException.conflict(error);
        o.setStatus(to);
        audit.log("PURCHASE_ORDER_" + to, "PurchaseOrder", id, o.getNumber());
        if ("PENDING_APPROVAL".equals(to)) events.publishEvent(new DomainEvent(DomainEvent.Type.PURCHASE_ORDER_SUBMITTED, TenantContext.orgId(),
                Map.of("orderId", id.toString(), "number", o.getNumber(), "total", o.getTotal(), "supplier", o.getSupplier().getName())));
        orders.flush();
        return toResponse(o);
    }

    @Transactional
    public OrderResponse submit(UUID id) { return transition(id, Set.of("DRAFT"), "PENDING_APPROVAL", "Only draft purchase orders can be submitted"); }

    @Transactional
    public OrderResponse approve(UUID id) { return transition(id, Set.of("PENDING_APPROVAL"), "APPROVED", "Only submitted purchase orders can be approved"); }

    @Transactional
    public OrderResponse cancel(UUID id) {
        PurchaseOrder o = locked(id);
        BigDecimal paid = jdbc.queryForObject("SELECT paid_amount FROM purchase_orders WHERE id = ?", BigDecimal.class, id);
        if (paid.signum() > 0) throw ApiException.conflict("This purchase order has recorded payments and cannot be cancelled");
        return transition(id, Set.of("DRAFT", "PENDING_APPROVAL", "APPROVED"), "CANCELLED", "Purchase orders with received goods cannot be cancelled");
    }

    @Transactional
    public OrderResponse receive(UUID id, ReceiptRequest r) {
        PurchaseOrder o = locked(id);
        if (!Set.of("APPROVED", "PARTIALLY_RECEIVED").contains(o.getStatus())) throw ApiException.conflict("Goods can only be received against an approved purchase order");
        String number = numbering.next("GRN");
        for (ReceiptLine line : r.items()) {
            PurchaseOrderItem item = o.getItems().stream().filter(i -> i.getId().equals(line.itemId())).findFirst()
                    .orElseThrow(() -> ApiException.notFound("Purchase order line"));
            if ((long) item.getReceivedQuantity() + line.quantity() > item.getQuantity())
                throw ApiException.conflict("Received quantity for " + item.getProduct().getName() + " exceeds the ordered quantity");
            item.setReceivedQuantity(item.getReceivedQuantity() + line.quantity());
            inventory.change(item.getProduct().getId(), o.getWarehouse().getId(), line.quantity(), "PURCHASE_RECEIPT", number, o.getNumber());
        }
        jdbc.update("INSERT INTO goods_receipts(id, organization_id, number, purchase_order_id, received_date, notes) VALUES (gen_random_uuid(),?,?,?,?,?)",
                TenantContext.orgId(), number, id, r.receivedDate(), r.notes());
        boolean complete = o.getItems().stream().allMatch(i -> i.getReceivedQuantity() == i.getQuantity());
        o.setStatus(complete ? "RECEIVED" : "PARTIALLY_RECEIVED");
        audit.log("GOODS_RECEIVED", "PurchaseOrder", id, number);
        orders.flush();
        return toResponse(o);
    }
}
