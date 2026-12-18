package com.nexora.catalog;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.UUID;

public final class CatalogDtos {
    private CatalogDtos() {}

    public record ProductRequest(@NotBlank @Size(max = 80) String sku, @NotBlank @Size(max = 200) String name, @Size(max = 1000) String description,
            UUID categoryId, UUID supplierId,
            @NotNull @PositiveOrZero @Digits(integer = 15, fraction = 2) BigDecimal costPrice,
            @NotNull @PositiveOrZero @Digits(integer = 15, fraction = 2) BigDecimal salePrice,
            @NotNull @PositiveOrZero Integer minStock) {}
    public record ProductResponse(UUID id, String sku, String name, String description, UUID categoryId, String category,
            UUID supplierId, String supplier, BigDecimal costPrice, BigDecimal salePrice, int minStock, long stock) {}
    public record CategoryRequest(@NotBlank @Size(max = 120) String name, @Size(max = 500) String description) {}
    public record CategoryResponse(UUID id, String name, String description) {}
    public record WarehouseRequest(@NotBlank @Size(max = 120) String name, @Size(max = 255) String location) {}
    public record WarehouseResponse(UUID id, String name, String location) {}
}
