package com.nexora.sales;

import com.nexora.catalog.ProductRepository;
import com.nexora.catalog.WarehouseRepository;
import com.nexora.common.*;
import com.nexora.crm.CustomerRepository;
import com.nexora.events.DomainEvent;
import com.nexora.events.DomainEvent.Type;
import com.nexora.inventory.InventoryService;
import com.nexora.sales.SalesDtos.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class SalesService {
    private final SalesOrderRepository orders;
    private final InvoiceRepository invoices;
    private final CustomerRepository customers;
    private final ProductRepository products;
    private final WarehouseRepository warehouses;
    private final InventoryService inventory;
    private final Numbering numbering;
    private final AuditService audit;
    private final SqlPages pages;
    private final JdbcTemplate jdbc;
    private final ApplicationEventPublisher events;

    public PageResponse<Map<String, Object>> list(String q, String status, UUID customerId, LocalDate from, LocalDate to, int page, int size) {
        List<Object> params = new ArrayList<>(List.of(TenantContext.orgId()));
        StringBuilder sql = new StringBuilder("""
                FROM sales_orders o JOIN customers c ON c.id = o.customer_id LEFT JOIN invoices i ON i.sales_order_id = o.id
                WHERE o.organization_id = ?""");
        if (q != null && !q.isBlank()) { sql.append(" AND (o.number ILIKE ? OR c.name ILIKE ?)"); params.add(SqlPages.like(q)); params.add(SqlPages.like(q)); }
        if (status != null && !status.isBlank()) { sql.append(" AND o.status = ?"); params.add(status); }
        if (customerId != null) { sql.append(" AND o.customer_id = ?"); params.add(customerId); }
        if (from != null) { sql.append(" AND o.order_date >= ?"); params.add(from); }
        if (to != null) { sql.append(" AND o.order_date <= ?"); params.add(to); }
        return pages.query("""
                o.id, o.number, o.status, o.order_date::text AS "orderDate", o.total, c.name AS customer, i.status AS "paymentStatus\"""",
                sql.toString(), "o.order_date DESC, o.number DESC", params, page, size);
    }

    private OrderResponse toResponse(SalesOrder o) {
        Optional<Invoice> inv = invoices.findByOrderId(o.getId());
        return new OrderResponse(o.getId(), o.getNumber(), o.getStatus(), o.getCustomer().getId(), o.getCustomer().getName(),
                o.getWarehouse().getId(), o.getWarehouse().getName(), o.getOrderDate(), o.getDiscount(), o.getTaxRate(),
                o.getSubtotal(), o.getTaxAmount(), o.getTotal(), o.getNotes(),
                o.getItems().stream().map(i -> new ItemResponse(i.getProduct().getId(), i.getProduct().getName(), i.getProduct().getSku(), i.getQuantity(), i.getUnitPrice(), i.getLineTotal())).toList(),
                inv.map(Invoice::getId).orElse(null), inv.map(Invoice::getNumber).orElse(null));
    }

    @Transactional(readOnly = true)
    public OrderResponse get(UUID id) {
        return toResponse(orders.findById(id).orElseThrow(() -> ApiException.notFound("Sales order")));
    }

    private SalesOrder locked(UUID id) {
        return orders.findForUpdate(id).orElseThrow(() -> ApiException.notFound("Sales order"));
    }

    @Transactional
    public OrderResponse save(UUID id, OrderRequest r) {
        SalesOrder o = id == null ? new SalesOrder() : locked(id);
        if (!"DRAFT".equals(o.getStatus())) throw ApiException.conflict("Only draft orders can be edited");
        o.setCustomer(customers.findByIdAndDeletedAtIsNull(r.customerId()).orElseThrow(() -> ApiException.notFound("Customer")));
        o.setWarehouse(warehouses.findById(r.warehouseId()).orElseThrow(() -> ApiException.notFound("Warehouse")));
        o.setOrderDate(r.orderDate());
        o.setNotes(r.notes());
        o.getItems().clear();
        BigDecimal subtotal = BigDecimal.ZERO;
        for (Line line : r.items()) {
            SalesOrderItem item = new SalesOrderItem();
            item.setOrder(o);
            item.setProduct(products.findByIdAndDeletedAtIsNull(line.productId()).orElseThrow(() -> ApiException.notFound("Product")));
            item.setQuantity(line.quantity());
            item.setUnitPrice(line.unitPrice() != null ? line.unitPrice() : item.getProduct().getSalePrice());
            item.setUnitCost(item.getProduct().getCostPrice());
            item.setLineTotal(item.getUnitPrice().multiply(BigDecimal.valueOf(line.quantity())));
            subtotal = subtotal.add(item.getLineTotal());
            o.getItems().add(item);
        }
        Totals t = Totals.of(subtotal, r.discount(), r.taxRate());
        o.setDiscount(r.discount());
        o.setTaxRate(r.taxRate());
        o.setSubtotal(t.subtotal());
        o.setTaxAmount(t.taxAmount());
        o.setTotal(t.total());
        if (id == null) o.setNumber(numbering.next("SO"));
        o = orders.saveAndFlush(o);
        audit.log(id == null ? "SALES_ORDER_CREATED" : "SALES_ORDER_UPDATED", "SalesOrder", o.getId(), o.getNumber());
        return toResponse(o);
    }

    @Transactional
    public OrderResponse confirm(UUID id) {
        SalesOrder o = locked(id);
        if (!"DRAFT".equals(o.getStatus())) throw ApiException.conflict("Only draft orders can be confirmed");
        // Stable lock order across products avoids deadlocks between concurrent confirmations.
        o.getItems().stream().sorted(Comparator.comparing(i -> i.getProduct().getId().toString())).forEach(i -> {
            i.setUnitCost(i.getProduct().getCostPrice());
            inventory.change(i.getProduct().getId(), o.getWarehouse().getId(), -i.getQuantity(), "SALE", o.getNumber(), null);
        });
        o.setStatus("CONFIRMED");
        audit.log("SALES_ORDER_CONFIRMED", "SalesOrder", id, o.getNumber());
        events.publishEvent(new DomainEvent(Type.SALES_ORDER_CONFIRMED, TenantContext.orgId(),
                Map.of("orderId", id.toString(), "number", o.getNumber(), "total", o.getTotal(), "customer", o.getCustomer().getName())));
        orders.flush();
        return toResponse(o);
    }

    @Transactional
    public OrderResponse cancel(UUID id) {
        SalesOrder o = locked(id);
        if ("CANCELLED".equals(o.getStatus())) throw ApiException.conflict("Order is already cancelled");
        if ("CONFIRMED".equals(o.getStatus())) {
            List<BigDecimal> paid = jdbc.queryForList("SELECT paid_amount FROM invoices WHERE sales_order_id = ? AND organization_id = ? FOR UPDATE", BigDecimal.class, id, TenantContext.orgId());
            if (!paid.isEmpty() && paid.getFirst().signum() > 0) throw ApiException.conflict("This order has recorded payments and cannot be cancelled");
            invoices.findByOrderId(id).ifPresent(i -> i.setStatus("VOID"));
            o.getItems().forEach(i -> inventory.change(i.getProduct().getId(), o.getWarehouse().getId(), i.getQuantity(), "SALE_CANCELLED", o.getNumber(), null));
        }
        o.setStatus("CANCELLED");
        audit.log("SALES_ORDER_CANCELLED", "SalesOrder", id, o.getNumber());
        orders.flush();
        return toResponse(o);
    }

    @Transactional
    public OrderResponse createInvoice(UUID id, int dueInDays) {
        SalesOrder o = locked(id);
        if (!"CONFIRMED".equals(o.getStatus())) throw ApiException.conflict("Confirm the order before generating an invoice");
        if (invoices.findByOrderId(id).isPresent()) throw ApiException.conflict("This order already has an invoice");
        if (o.getTotal().signum() == 0) throw ApiException.conflict("A zero-value order cannot be invoiced");
        Invoice inv = new Invoice();
        inv.setNumber(numbering.next("INV"));
        inv.setOrder(o);
        inv.setCustomer(o.getCustomer());
        inv.setIssueDate(LocalDate.now());
        inv.setDueDate(LocalDate.now().plusDays(dueInDays));
        inv.setSubtotal(o.getSubtotal());
        inv.setDiscount(o.getDiscount());
        inv.setTaxAmount(o.getTaxAmount());
        inv.setTotal(o.getTotal());
        for (SalesOrderItem oi : o.getItems()) {
            InvoiceItem ii = new InvoiceItem();
            ii.setInvoice(inv);
            ii.setDescription(oi.getProduct().getName());
            ii.setQuantity(oi.getQuantity());
            ii.setUnitPrice(oi.getUnitPrice());
            ii.setLineTotal(oi.getLineTotal());
            inv.getItems().add(ii);
        }
        invoices.saveAndFlush(inv);
        audit.log("INVOICE_CREATED", "Invoice", inv.getId(), inv.getNumber());
        events.publishEvent(new DomainEvent(Type.INVOICE_CREATED, TenantContext.orgId(),
                Map.of("invoiceId", inv.getId().toString(), "number", inv.getNumber(), "total", inv.getTotal(), "customer", o.getCustomer().getName())));
        return toResponse(o);
    }

    public PageResponse<Map<String, Object>> listInvoices(String q, String status, boolean outstanding, int page, int size) {
        List<Object> params = new ArrayList<>(List.of(TenantContext.orgId()));
        StringBuilder sql = new StringBuilder(" FROM invoices i JOIN customers c ON c.id = i.customer_id WHERE i.organization_id = ?");
        if (q != null && !q.isBlank()) { sql.append(" AND (i.number ILIKE ? OR c.name ILIKE ?)"); params.add(SqlPages.like(q)); params.add(SqlPages.like(q)); }
        if (status != null && !status.isBlank()) { sql.append(" AND i.status = ?"); params.add(status); }
        if (outstanding) sql.append(" AND i.status IN ('UNPAID','PARTIALLY_PAID')");
        return pages.query("""
                i.id, i.number, i.status, i.issue_date::text AS "issueDate", i.due_date::text AS "dueDate", i.total,
                i.paid_amount AS "paidAmount", i.total - i.paid_amount AS outstanding, c.name AS customer,
                (i.status IN ('UNPAID','PARTIALLY_PAID') AND i.due_date < current_date) AS overdue""",
                sql.toString(), "i.issue_date DESC, i.number DESC", params, page, size);
    }

    @Transactional(readOnly = true)
    public byte[] invoicePdf(UUID id) {
        Invoice inv = invoices.findById(id).orElseThrow(() -> ApiException.notFound("Invoice"));
        Map<String, Object> org = jdbc.queryForMap("SELECT name, currency FROM organizations WHERE id = ?", TenantContext.orgId());
        String cur = " " + org.get("currency");
        List<String> intro = List.of("From: " + org.get("name"), "Bill to: " + inv.getCustomer().getName(),
                "Issue date: " + inv.getIssueDate() + "    Due date: " + inv.getDueDate(), "Status: " + inv.getStatus());
        List<List<?>> rows = inv.getItems().stream().<List<?>>map(i -> List.of(i.getDescription(), i.getQuantity(), i.getUnitPrice(), i.getLineTotal())).toList();
        return Exporter.pdfBytes("Invoice " + inv.getNumber(), intro, List.of("Description", "Quantity", "Unit price", "Amount"), rows,
                List.of("Subtotal: " + inv.getSubtotal() + cur, "Discount: " + inv.getDiscount() + cur, "Tax: " + inv.getTaxAmount() + cur,
                        "Total: " + inv.getTotal() + cur, "Paid: " + inv.getPaidAmount() + cur, "Balance due: " + inv.getTotal().subtract(inv.getPaidAmount()) + cur));
    }
}
