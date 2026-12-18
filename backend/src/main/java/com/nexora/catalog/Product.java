package com.nexora.catalog;

import com.nexora.common.TenantEntity;
import com.nexora.crm.Supplier;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "products")
public class Product extends TenantEntity {
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id")
    private Category category;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "supplier_id")
    private Supplier supplier;
    private String sku;
    private String name;
    private String description;
    @Column(name = "cost_price")
    private BigDecimal costPrice;
    @Column(name = "sale_price")
    private BigDecimal salePrice;
    @Column(name = "min_stock")
    private int minStock;
    @Column(name = "deleted_at")
    private Instant deletedAt;
}
