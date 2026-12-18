package com.nexora.crm;

import com.nexora.common.TenantEntity;
import jakarta.persistence.*;
import java.time.Instant;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "customers")
public class Customer extends TenantEntity {
    private String name;
    private String email;
    private String phone;
    private String company;
    private String address;
    private String status = "ACTIVE";
    @Column(name = "deleted_at")
    private Instant deletedAt;
}
