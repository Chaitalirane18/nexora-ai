package com.nexora.crm;

import com.nexora.common.ApiResponse;
import com.nexora.common.Exporter;
import com.nexora.common.PageResponse;
import com.nexora.crm.CrmDtos.*;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class CrmController {
    private final CrmService service;

    @GetMapping("/customers")
    @PreAuthorize("hasAuthority('CUSTOMER_READ')")
    ApiResponse<PageResponse<CustomerResponse>> customers(@RequestParam(required = false) String q, @RequestParam(required = false) String status,
            @PageableDefault(sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return ApiResponse.ok(service.listCustomers(q, status, pageable));
    }

    @GetMapping("/customers/export")
    @PreAuthorize("hasAuthority('CUSTOMER_READ')")
    ResponseEntity<byte[]> export(@RequestParam(required = false) String q, @RequestParam(required = false) String status) {
        return Exporter.csv("customers", List.of("Name", "Email", "Phone", "Company", "Address", "Status"), service.exportCustomers(q, status));
    }

    @GetMapping("/customers/{id}")
    @PreAuthorize("hasAuthority('CUSTOMER_READ')")
    ApiResponse<Map<String, Object>> customer(@PathVariable UUID id) { return ApiResponse.ok(service.customerProfile(id)); }

    @PostMapping("/customers")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('CUSTOMER_WRITE')")
    ApiResponse<CustomerResponse> create(@Valid @RequestBody CustomerRequest r) { return ApiResponse.ok(service.saveCustomer(null, r)); }

    @PutMapping("/customers/{id}")
    @PreAuthorize("hasAuthority('CUSTOMER_WRITE')")
    ApiResponse<CustomerResponse> update(@PathVariable UUID id, @Valid @RequestBody CustomerRequest r) { return ApiResponse.ok(service.saveCustomer(id, r)); }

    @DeleteMapping("/customers/{id}")
    @PreAuthorize("hasAuthority('CUSTOMER_DELETE')")
    ApiResponse<Void> delete(@PathVariable UUID id) { service.deleteCustomer(id); return ApiResponse.ok(null); }

    @GetMapping("/suppliers")
    @PreAuthorize("hasAuthority('SUPPLIER_READ')")
    ApiResponse<PageResponse<SupplierResponse>> suppliers(@RequestParam(required = false) String q, @RequestParam(required = false) String status,
            @PageableDefault(sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return ApiResponse.ok(service.listSuppliers(q, status, pageable));
    }

    @GetMapping("/suppliers/{id}")
    @PreAuthorize("hasAuthority('SUPPLIER_READ')")
    ApiResponse<Map<String, Object>> supplier(@PathVariable UUID id) { return ApiResponse.ok(service.supplierProfile(id)); }

    @PostMapping("/suppliers")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('SUPPLIER_WRITE')")
    ApiResponse<SupplierResponse> createSupplier(@Valid @RequestBody SupplierRequest r) { return ApiResponse.ok(service.saveSupplier(null, r)); }

    @PutMapping("/suppliers/{id}")
    @PreAuthorize("hasAuthority('SUPPLIER_WRITE')")
    ApiResponse<SupplierResponse> updateSupplier(@PathVariable UUID id, @Valid @RequestBody SupplierRequest r) { return ApiResponse.ok(service.saveSupplier(id, r)); }

    @DeleteMapping("/suppliers/{id}")
    @PreAuthorize("hasAuthority('SUPPLIER_DELETE')")
    ApiResponse<Void> deleteSupplier(@PathVariable UUID id) { service.deleteSupplier(id); return ApiResponse.ok(null); }
}
