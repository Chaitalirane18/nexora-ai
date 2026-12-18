package com.nexora.sales;

import com.nexora.catalog.Warehouse;
import com.nexora.common.TenantEntity;
import com.nexora.crm.Customer;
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
@Table(name = "sales_orders")
public class SalesOrder extends TenantEntity {
    private String number;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "customer_id")
    private Customer customer;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "warehouse_id")
    private Warehouse warehouse;
    private String status = "DRAFT";
    @Column(name = "order_date")
    private LocalDate orderDate;
    private BigDecimal discount;
    @Column(name = "tax_rate")
    private BigDecimal taxRate;
    private BigDecimal subtotal;
    @Column(name = "tax_amount")
    private BigDecimal taxAmount;
    private BigDecimal total;
    private String notes;
    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<SalesOrderItem> items = new ArrayList<>();
}
