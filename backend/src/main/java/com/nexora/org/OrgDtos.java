package com.nexora.org;

import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.UUID;

public final class OrgDtos {
    private OrgDtos() {}

    public record OrganizationUpdate(@NotBlank @Size(max = 160) String name, @NotBlank @Pattern(regexp = "[A-Z]{3}", message = "Use a 3-letter currency code") String currency) {}
    public record DepartmentRequest(@NotBlank @Size(max = 120) String name) {}
    public record Department(UUID id, String name, long members) {}
    public record Member(UUID id, UUID userId, String fullName, String email, String role, UUID departmentId, String department, String jobTitle, boolean active) {}
    public record MemberUpdate(@NotBlank @Pattern(regexp = "ORGANIZATION_ADMIN|MANAGER|EMPLOYEE") String role, UUID departmentId, @Size(max = 120) String jobTitle, boolean active) {}
    public record InvitationRequest(@NotBlank @Email String email, @NotBlank @Pattern(regexp = "ORGANIZATION_ADMIN|MANAGER|EMPLOYEE") String role) {}
    public record Invitation(UUID id, String email, String role, Instant expiresAt, String link) {}
    public record AuditEntry(UUID id, String user, String action, String entityType, UUID entityId, String details, Instant createdAt) {}
}
