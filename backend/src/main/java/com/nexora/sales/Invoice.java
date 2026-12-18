package com.nexora.sales;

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
@Table(name = "invoices")
public class Invoice extends TenantEntity {
    private String number;
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sales_order_id")
    private SalesOrder order;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "customer_id")
    private Customer customer;
    private String status = "UNPAID";
    @Column(name = "issue_date")
    private LocalDate issueDate;
    @Column(name = "due_date")
    private LocalDate dueDate;
    private BigDecimal subtotal;
    private BigDecimal discount;
    @Column(name = "tax_amount")
    private BigDecimal taxAmount;
    private BigDecimal total;
    // Owned by PaymentService, which updates it under a row lock.
    @Column(name = "paid_amount", insertable = false, updatable = false)
    private BigDecimal paidAmount;
    @OneToMany(mappedBy = "invoice", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<InvoiceItem> items = new ArrayList<>();
}
