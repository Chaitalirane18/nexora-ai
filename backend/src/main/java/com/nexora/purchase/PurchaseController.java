package com.nexora.purchase;

import com.nexora.common.ApiResponse;
import com.nexora.common.PageResponse;
import com.nexora.purchase.PurchaseDtos.*;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/purchase-orders")
@RequiredArgsConstructor
public class PurchaseController {
    private static final String READ = "hasAuthority('PURCHASE_READ')", WRITE = "hasAuthority('PURCHASE_WRITE')";
    private final PurchaseService service;

    @GetMapping @PreAuthorize(READ)
    ApiResponse<PageResponse<Map<String, Object>>> list(@RequestParam(required = false) String q, @RequestParam(required = false) String status,
            @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(service.list(q, status, from, to, page, size));
    }

    @GetMapping("/{id}") @PreAuthorize(READ)
    ApiResponse<OrderResponse> get(@PathVariable UUID id) { return ApiResponse.ok(service.get(id)); }

    @PostMapping @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(WRITE)
    ApiResponse<OrderResponse> create(@Valid @RequestBody OrderRequest r) { return ApiResponse.ok(service.save(null, r)); }

    @PutMapping("/{id}") @PreAuthorize(WRITE)
    ApiResponse<OrderResponse> update(@PathVariable UUID id, @Valid @RequestBody OrderRequest r) { return ApiResponse.ok(service.save(id, r)); }

    @PostMapping("/{id}/submit") @PreAuthorize(WRITE)
    ApiResponse<OrderResponse> submit(@PathVariable UUID id) { return ApiResponse.ok(service.submit(id)); }

    @PostMapping("/{id}/approve") @PreAuthorize("hasAuthority('PURCHASE_APPROVE')")
    ApiResponse<OrderResponse> approve(@PathVariable UUID id) { return ApiResponse.ok(service.approve(id)); }

    @PostMapping("/{id}/cancel") @PreAuthorize(WRITE)
    ApiResponse<OrderResponse> cancel(@PathVariable UUID id) { return ApiResponse.ok(service.cancel(id)); }

    @PostMapping("/{id}/receipts") @PreAuthorize(WRITE)
    ApiResponse<OrderResponse> receive(@PathVariable UUID id, @Valid @RequestBody ReceiptRequest r) { return ApiResponse.ok(service.receive(id, r)); }
}
