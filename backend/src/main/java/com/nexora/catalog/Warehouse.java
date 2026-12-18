package com.nexora.catalog;

import com.nexora.common.TenantEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "warehouses")
public class Warehouse extends TenantEntity {
    private String name;
    private String location;
}
