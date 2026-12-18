package com.nexora.org;

import com.nexora.common.ApiResponse;
import com.nexora.org.OrgDtos.*;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class OrgController {
    private final OrgService service;

    @PutMapping("/organization")
    @PreAuthorize("hasAuthority('ORG_MANAGE')")
    ApiResponse<Void> update(@Valid @RequestBody OrganizationUpdate r) { service.update(r); return ApiResponse.ok(null); }

    @GetMapping("/departments")
    @PreAuthorize("hasAuthority('MEMBER_READ')")
    ApiResponse<List<Department>> departments() { return ApiResponse.ok(service.departments()); }

    @PostMapping("/departments")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('MEMBER_MANAGE')")
    ApiResponse<Void> create(@Valid @RequestBody DepartmentRequest r) { service.saveDepartment(null, r); return ApiResponse.ok(null); }

    @PutMapping("/departments/{id}")
    @PreAuthorize("hasAuthority('MEMBER_MANAGE')")
    ApiResponse<Void> rename(@PathVariable UUID id, @Valid @RequestBody DepartmentRequest r) { service.saveDepartment(id, r); return ApiResponse.ok(null); }

    @DeleteMapping("/departments/{id}")
    @PreAuthorize("hasAuthority('MEMBER_MANAGE')")
    ApiResponse<Void> delete(@PathVariable UUID id) { service.deleteDepartment(id); return ApiResponse.ok(null); }

    @GetMapping("/members")
    @PreAuthorize("hasAuthority('MEMBER_READ')")
    ApiResponse<List<Member>> members() { return ApiResponse.ok(service.members()); }

    @PutMapping("/members/{id}")
    @PreAuthorize("hasAuthority('MEMBER_MANAGE')")
    ApiResponse<Void> member(@PathVariable UUID id, @Valid @RequestBody MemberUpdate r) { service.updateMember(id, r); return ApiResponse.ok(null); }

    @GetMapping("/invitations")
    @PreAuthorize("hasAuthority('MEMBER_MANAGE')")
    ApiResponse<List<Invitation>> invitations() { return ApiResponse.ok(service.invitations()); }

    @PostMapping("/invitations")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('MEMBER_MANAGE')")
    ApiResponse<Invitation> invite(@Valid @RequestBody InvitationRequest r) { return ApiResponse.ok(service.invite(r)); }

    @DeleteMapping("/invitations/{id}")
    @PreAuthorize("hasAuthority('MEMBER_MANAGE')")
    ApiResponse<Void> revoke(@PathVariable UUID id) { service.revokeInvitation(id); return ApiResponse.ok(null); }

    @GetMapping("/audit-logs")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    ApiResponse<List<AuditEntry>> audit(@RequestParam(defaultValue = "0") int page) { return ApiResponse.ok(service.auditLog(page)); }

    @GetMapping("/admin/organizations")
    @PreAuthorize("hasAuthority('PLATFORM_ADMIN')")
    ApiResponse<List<Map<String, Object>>> all() { return ApiResponse.ok(service.allOrganizations()); }
}
