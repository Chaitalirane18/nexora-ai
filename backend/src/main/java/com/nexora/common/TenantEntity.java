package com.nexora.common;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.TenantId;

@Getter
@Setter
@MappedSuperclass
public abstract class TenantEntity extends BaseEntity {
    @TenantId
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;
}
