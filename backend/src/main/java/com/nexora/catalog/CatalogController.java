package com.nexora.catalog;

import com.nexora.catalog.CatalogDtos.*;
import com.nexora.common.ApiResponse;
import com.nexora.common.PageResponse;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class CatalogController {
    private static final String READ = "hasAuthority('PRODUCT_READ')", WRITE = "hasAuthority('PRODUCT_WRITE')";
    private static final String STOCK_READ = "hasAuthority('INVENTORY_READ')", STOCK_WRITE = "hasAuthority('INVENTORY_WRITE')";
    private final CatalogService service;

    @GetMapping("/products") @PreAuthorize(READ)
    ApiResponse<PageResponse<ProductResponse>> list(@RequestParam(required = false) String q, @RequestParam(required = false) UUID categoryId,
            @PageableDefault(sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return ApiResponse.ok(service.list(q, categoryId, pageable));
    }

    @GetMapping("/products/{id}") @PreAuthorize(READ)
    ApiResponse<ProductResponse> get(@PathVariable UUID id) { return ApiResponse.ok(service.get(id)); }

    @PostMapping("/products") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(WRITE)
    ApiResponse<ProductResponse> create(@Valid @RequestBody ProductRequest r) { return ApiResponse.ok(service.save(null, r)); }

    @PutMapping("/products/{id}") @PreAuthorize(WRITE)
    ApiResponse<ProductResponse> update(@PathVariable UUID id, @Valid @RequestBody ProductRequest r) { return ApiResponse.ok(service.save(id, r)); }

    @DeleteMapping("/products/{id}") @PreAuthorize(WRITE)
    ApiResponse<Void> delete(@PathVariable UUID id) { service.delete(id); return ApiResponse.ok(null); }

    @GetMapping("/categories") @PreAuthorize(READ)
    ApiResponse<List<CategoryResponse>> categories() { return ApiResponse.ok(service.categories()); }

    @PostMapping("/categories") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(WRITE)
    ApiResponse<CategoryResponse> createCategory(@Valid @RequestBody CategoryRequest r) { return ApiResponse.ok(service.saveCategory(null, r)); }

    @PutMapping("/categories/{id}") @PreAuthorize(WRITE)
    ApiResponse<CategoryResponse> updateCategory(@PathVariable UUID id, @Valid @RequestBody CategoryRequest r) { return ApiResponse.ok(service.saveCategory(id, r)); }

    @DeleteMapping("/categories/{id}") @PreAuthorize(WRITE)
    ApiResponse<Void> deleteCategory(@PathVariable UUID id) { service.deleteCategory(id); return ApiResponse.ok(null); }

    @GetMapping("/warehouses") @PreAuthorize(STOCK_READ)
    ApiResponse<List<WarehouseResponse>> warehouses() { return ApiResponse.ok(service.warehouses()); }

    @PostMapping("/warehouses") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(STOCK_WRITE)
    ApiResponse<WarehouseResponse> createWarehouse(@Valid @RequestBody WarehouseRequest r) { return ApiResponse.ok(service.saveWarehouse(null, r)); }

    @PutMapping("/warehouses/{id}") @PreAuthorize(STOCK_WRITE)
    ApiResponse<WarehouseResponse> updateWarehouse(@PathVariable UUID id, @Valid @RequestBody WarehouseRequest r) { return ApiResponse.ok(service.saveWarehouse(id, r)); }

    @DeleteMapping("/warehouses/{id}") @PreAuthorize(STOCK_WRITE)
    ApiResponse<Void> deleteWarehouse(@PathVariable UUID id) { service.deleteWarehouse(id); return ApiResponse.ok(null); }
}
