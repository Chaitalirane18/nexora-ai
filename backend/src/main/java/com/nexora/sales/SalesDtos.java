package com.nexora.sales;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class SalesDtos {
    private SalesDtos() {}

    public record Line(@NotNull UUID productId, @NotNull @Positive @Max(1000000) Integer quantity,
            @PositiveOrZero @Digits(integer = 15, fraction = 2) BigDecimal unitPrice) {}
    public record OrderRequest(@NotNull UUID customerId, @NotNull UUID warehouseId, @NotNull LocalDate orderDate,
            @NotNull @PositiveOrZero @Digits(integer = 15, fraction = 2) BigDecimal discount,
            @NotNull @DecimalMin("0") @DecimalMax("100") @Digits(integer = 3, fraction = 3) BigDecimal taxRate,
            @Size(max = 1000) String notes, @NotEmpty(message = "Add at least one product") @Valid List<Line> items) {}
    public record ItemResponse(UUID productId, String product, String sku, int quantity, BigDecimal unitPrice, BigDecimal lineTotal) {}
    public record OrderResponse(UUID id, String number, String status, UUID customerId, String customer, UUID warehouseId, String warehouse,
            LocalDate orderDate, BigDecimal discount, BigDecimal taxRate, BigDecimal subtotal, BigDecimal taxAmount, BigDecimal total,
            String notes, List<ItemResponse> items, UUID invoiceId, String invoiceNumber) {}
    public record InvoiceRequest(@NotNull @Min(0) @Max(365) Integer dueInDays) {}
}
