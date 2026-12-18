package com.nexora.purchase;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class PurchaseDtos {
    private PurchaseDtos() {}

    public record Line(@NotNull UUID productId, @NotNull @Positive @Max(1000000) Integer quantity,
            @PositiveOrZero @Digits(integer = 15, fraction = 2) BigDecimal unitCost) {}
    public record OrderRequest(@NotNull UUID supplierId, @NotNull UUID warehouseId, @NotNull LocalDate orderDate, LocalDate expectedDate,
            @NotNull @DecimalMin("0") @DecimalMax("100") @Digits(integer = 3, fraction = 3) BigDecimal taxRate,
            @Size(max = 1000) String notes, @NotEmpty(message = "Add at least one product") @Valid List<Line> items) {}
    public record ItemResponse(UUID id, UUID productId, String product, String sku, int quantity, int receivedQuantity, BigDecimal unitCost, BigDecimal lineTotal) {}
    public record OrderResponse(UUID id, String number, String status, UUID supplierId, String supplier, UUID warehouseId, String warehouse,
            LocalDate orderDate, LocalDate expectedDate, BigDecimal taxRate, BigDecimal subtotal, BigDecimal taxAmount, BigDecimal total,
            BigDecimal paidAmount, String notes, List<ItemResponse> items) {}
    public record ReceiptLine(@NotNull UUID itemId, @NotNull @Positive Integer quantity) {}
    public record ReceiptRequest(@NotNull LocalDate receivedDate, @Size(max = 1000) String notes,
            @NotEmpty(message = "Enter at least one received quantity") @Valid List<ReceiptLine> items) {}
}
