package com.nexora.crm;

import com.nexora.common.*;
import com.nexora.crm.CrmDtos.*;
import jakarta.persistence.criteria.Predicate;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CrmService {
    private final CustomerRepository customers;
    private final SupplierRepository suppliers;
    private final JdbcTemplate jdbc;
    private final AuditService audit;

    private static <T> Specification<T> filter(String q, String status, List<String> fields) {
        return (root, query, cb) -> {
            List<Predicate> ps = new ArrayList<>();
            ps.add(cb.isNull(root.get("deletedAt")));
            if (status != null && !status.isBlank()) ps.add(cb.equal(root.get("status"), status));
            if (q != null && !q.isBlank()) {
                String like = SqlPages.like(q.toLowerCase(Locale.ROOT));
                ps.add(cb.or(fields.stream().map(f -> cb.like(cb.lower(root.get(f)), like, '\\')).toArray(Predicate[]::new)));
            }
            return cb.and(ps.toArray(Predicate[]::new));
        };
    }

    public PageResponse<CustomerResponse> listCustomers(String q, String status, Pageable pageable) {
        return PageResponse.of(customers.findAll(filter(q, status, List.of("name", "email", "company")), pageable), CrmMapper::toResponse);
    }

    public List<List<?>> exportCustomers(String q, String status) {
        return customers.findAll(CrmService.<Customer>filter(q, status, List.of("name", "email", "company")), Sort.by("name")).stream()
                .<List<?>>map(c -> Arrays.asList(c.getName(), c.getEmail(), c.getPhone(), c.getCompany(), c.getAddress(), c.getStatus())).toList();
    }

    private Customer customer(UUID id) {
        return customers.findByIdAndDeletedAtIsNull(id).orElseThrow(() -> ApiException.notFound("Customer"));
    }

    public Map<String, Object> customerProfile(UUID id) {
        Customer c = customer(id);
        UUID org = TenantContext.orgId();
        boolean sales = TenantContext.require().permissions().contains("SALES_READ");
        List<Map<String, Object>> orders = sales ? jdbc.queryForList("""
                SELECT id, number, status, order_date::text AS "orderDate", total FROM sales_orders
                WHERE organization_id = ? AND customer_id = ? ORDER BY order_date DESC LIMIT 100""", org, id) : List.of();
        List<Map<String, Object>> invoices = sales ? jdbc.queryForList("""
                SELECT id, number, status, due_date::text AS "dueDate", total, total - paid_amount AS outstanding FROM invoices
                WHERE organization_id = ? AND customer_id = ? ORDER BY issue_date DESC LIMIT 100""", org, id) : List.of();
        BigDecimal outstanding = sales ? jdbc.queryForObject("SELECT coalesce(sum(total - paid_amount), 0) FROM invoices WHERE organization_id = ? AND customer_id = ? AND status <> 'VOID'", BigDecimal.class, org, id) : BigDecimal.ZERO;
        return Map.of("customer", CrmMapper.toResponse(c), "orders", orders, "invoices", invoices, "outstanding", outstanding);
    }

    @Transactional
    public CustomerResponse saveCustomer(UUID id, CustomerRequest r) {
        Customer c = id == null ? new Customer() : customer(id);
        CrmMapper.apply(c, r);
        c = customers.saveAndFlush(c);
        audit.log(id == null ? "CUSTOMER_CREATED" : "CUSTOMER_UPDATED", "Customer", c.getId(), c.getName());
        return CrmMapper.toResponse(c);
    }

    @Transactional
    public void deleteCustomer(UUID id) {
        Customer c = customer(id);
        c.setDeletedAt(Instant.now());
        audit.log("CUSTOMER_DELETED", "Customer", id, c.getName());
    }

    public PageResponse<SupplierResponse> listSuppliers(String q, String status, Pageable pageable) {
        return PageResponse.of(suppliers.findAll(filter(q, status, List.of("name", "email", "contactPerson")), pageable), CrmMapper::toResponse);
    }

    private Supplier supplier(UUID id) {
        return suppliers.findByIdAndDeletedAtIsNull(id).orElseThrow(() -> ApiException.notFound("Supplier"));
    }

    public Map<String, Object> supplierProfile(UUID id) {
        Supplier s = supplier(id);
        UUID org = TenantContext.orgId();
        boolean purchases = TenantContext.require().permissions().contains("PURCHASE_READ");
        List<Map<String, Object>> orders = purchases ? jdbc.queryForList("""
                SELECT id, number, status, order_date::text AS "orderDate", total, total - paid_amount AS outstanding FROM purchase_orders
                WHERE organization_id = ? AND supplier_id = ? ORDER BY order_date DESC LIMIT 100""", org, id) : List.of();
        Map<String, Object> performance = purchases ? jdbc.queryForMap("""
                SELECT count(*) FILTER (WHERE po.status <> 'CANCELLED') AS "totalOrders",
                  coalesce(sum(po.total) FILTER (WHERE po.status NOT IN ('CANCELLED','DRAFT')), 0) AS "totalValue",
                  count(*) FILTER (WHERE po.status IN ('DRAFT','PENDING_APPROVAL','APPROVED','PARTIALLY_RECEIVED')) AS "pendingOrders",
                  count(*) FILTER (WHERE po.status = 'RECEIVED') AS "completedOrders",
                  round(100.0 * count(*) FILTER (WHERE po.status = 'RECEIVED' AND po.expected_date IS NOT NULL AND gr.last_date <= po.expected_date)
                        / nullif(count(*) FILTER (WHERE po.status = 'RECEIVED' AND po.expected_date IS NOT NULL), 0), 1) AS "onTimeRate"
                FROM purchase_orders po
                LEFT JOIN (SELECT purchase_order_id, max(received_date) AS last_date FROM goods_receipts WHERE organization_id = ? GROUP BY 1) gr ON gr.purchase_order_id = po.id
                WHERE po.organization_id = ? AND po.supplier_id = ?""", org, org, id) : Map.of();
        return Map.of("supplier", CrmMapper.toResponse(s), "orders", orders, "performance", performance);
    }

    @Transactional
    public SupplierResponse saveSupplier(UUID id, SupplierRequest r) {
        Supplier s = id == null ? new Supplier() : supplier(id);
        CrmMapper.apply(s, r);
        s = suppliers.saveAndFlush(s);
        audit.log(id == null ? "SUPPLIER_CREATED" : "SUPPLIER_UPDATED", "Supplier", s.getId(), s.getName());
        return CrmMapper.toResponse(s);
    }

    @Transactional
    public void deleteSupplier(UUID id) {
        Supplier s = supplier(id);
        s.setDeletedAt(Instant.now());
        audit.log("SUPPLIER_DELETED", "Supplier", id, s.getName());
    }
}
