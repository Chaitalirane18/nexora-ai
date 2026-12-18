package com.nexora.purchase;

import com.nexora.catalog.Warehouse;
import com.nexora.common.TenantEntity;
import com.nexora.crm.Supplier;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "purchase_orders")
public class PurchaseOrder extends TenantEntity {
    private String number;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "supplier_id")
    private Supplier supplier;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "warehouse_id")
    private Warehouse warehouse;
    private String status = "DRAFT";
    @Column(name = "order_date")
    private LocalDate orderDate;
    @Column(name = "expected_date")
    private LocalDate expectedDate;
    @Column(name = "tax_rate")
    private BigDecimal taxRate;
    private BigDecimal subtotal;
    @Column(name = "tax_amount")
    private BigDecimal taxAmount;
    private BigDecimal total;
    // Owned by PaymentService, which updates it under a row lock.
    @Column(name = "paid_amount", insertable = false, updatable = false)
    private BigDecimal paidAmount;
    private String notes;
    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<PurchaseOrderItem> items = new ArrayList<>();
}
