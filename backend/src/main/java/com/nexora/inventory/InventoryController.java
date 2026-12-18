package com.nexora.inventory;

import com.nexora.common.ApiResponse;
import com.nexora.common.PageResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/inventory")
@RequiredArgsConstructor
public class InventoryController {
    private static final String READ = "hasAuthority('INVENTORY_READ')", WRITE = "hasAuthority('INVENTORY_WRITE')";
    private final InventoryService service;

    record Adjustment(@NotNull UUID productId, @NotNull UUID warehouseId, @NotNull @Min(-1000000) @Max(1000000) Integer quantity, @NotBlank @Size(max = 500) String note) {}
    record Transfer(@NotNull UUID productId, @NotNull UUID fromWarehouseId, @NotNull UUID toWarehouseId, @NotNull @Positive @Max(1000000) Integer quantity, @Size(max = 500) String note) {}

    @GetMapping @PreAuthorize(READ)
    ApiResponse<PageResponse<Map<String, Object>>> stock(@RequestParam(required = false) String q, @RequestParam(defaultValue = "false") boolean lowStock,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(service.stock(q, lowStock, page, size));
    }

    @GetMapping("/valuation") @PreAuthorize(READ)
    ApiResponse<Map<String, Object>> valuation() { return ApiResponse.ok(service.valuation()); }

    @GetMapping("/products/{id}/warehouses") @PreAuthorize(READ)
    ApiResponse<List<Map<String, Object>>> byWarehouse(@PathVariable UUID id) { return ApiResponse.ok(service.byWarehouse(id)); }

    @GetMapping("/movements") @PreAuthorize(READ)
    ApiResponse<PageResponse<Map<String, Object>>> movements(@RequestParam(required = false) UUID productId,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(service.movements(productId, page, size));
    }

    @PostMapping("/adjustments") @PreAuthorize(WRITE)
    ApiResponse<Void> adjust(@Valid @RequestBody Adjustment r) {
        service.adjust(r.productId(), r.warehouseId(), r.quantity(), r.note());
        return ApiResponse.ok(null);
    }

    @PostMapping("/transfers") @PreAuthorize(WRITE)
    ApiResponse<Void> transfer(@Valid @RequestBody Transfer r) {
        service.transfer(r.productId(), r.fromWarehouseId(), r.toWarehouseId(), r.quantity(), r.note());
        return ApiResponse.ok(null);
    }
}
