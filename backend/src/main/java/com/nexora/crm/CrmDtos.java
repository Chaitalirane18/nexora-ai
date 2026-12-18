package com.nexora.crm;

import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.UUID;

public final class CrmDtos {
    private CrmDtos() {}

    public record CustomerRequest(@NotBlank @Size(max = 160) String name, @Email @Size(max = 255) String email,
            @Size(max = 40) String phone, @Size(max = 160) String company, @Size(max = 500) String address,
            @NotBlank @Pattern(regexp = "ACTIVE|INACTIVE") String status) {}
    public record CustomerResponse(UUID id, String name, String email, String phone, String company, String address, String status, Instant createdAt) {}
    public record SupplierRequest(@NotBlank @Size(max = 160) String name, @Email @Size(max = 255) String email,
            @Size(max = 40) String phone, @Size(max = 160) String contactPerson, @Size(max = 500) String address,
            @NotBlank @Pattern(regexp = "ACTIVE|INACTIVE") String status) {}
    public record SupplierResponse(UUID id, String name, String email, String phone, String contactPerson, String address, String status, Instant createdAt) {}
}
