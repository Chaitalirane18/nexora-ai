package com.nexora.catalog;

import com.nexora.common.TenantEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "categories")
public class Category extends TenantEntity {
    private String name;
    private String description;
}
