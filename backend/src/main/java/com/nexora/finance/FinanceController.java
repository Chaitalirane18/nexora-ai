package com.nexora.finance;

import com.nexora.common.ApiResponse;
import com.nexora.common.PageResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class FinanceController {
    private final FinanceService service;

    // Deliberately no card number / CVV fields: only the method and an external reference are stored.
    public record PaymentRequest(UUID invoiceId, UUID purchaseOrderId,
            @NotNull @Positive @Digits(integer = 15, fraction = 2) BigDecimal amount,
            @NotBlank @Pattern(regexp = "CASH|BANK_TRANSFER|CARD|CHEQUE|UPI|OTHER") String method,
            @Size(max = 120) @Pattern(regexp = "(?!.*\\d[\\d -]{11,}\\d).*", message = "Do not enter card or account numbers here") String reference,
            @NotNull @PastOrPresent LocalDate paymentDate, @Size(max = 500) String notes) {}

    public record ExpenseRequest(@NotBlank @Size(max = 80) String category, @NotBlank @Size(max = 500) String description,
            @NotNull @Positive @Digits(integer = 15, fraction = 2) BigDecimal amount,
            @NotNull LocalDate expenseDate, @Size(max = 120) String reference) {}

    @GetMapping("/payments") @PreAuthorize("hasAuthority('PAYMENT_READ')")
    ApiResponse<PageResponse<Map<String, Object>>> payments(@RequestParam(required = false) String direction,
            @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(service.payments(direction, from, to, page, size));
    }

    @PostMapping("/payments") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize("hasAuthority('PAYMENT_WRITE')")
    ApiResponse<UUID> pay(@Valid @RequestBody PaymentRequest r) { return ApiResponse.ok(service.recordPayment(r)); }

    @GetMapping("/expenses") @PreAuthorize("hasAuthority('EXPENSE_READ')")
    ApiResponse<PageResponse<Map<String, Object>>> expenses(@RequestParam(required = false) String q,
            @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(service.expenses(q, from, to, page, size));
    }

    @PostMapping("/expenses") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize("hasAuthority('EXPENSE_WRITE')")
    ApiResponse<UUID> create(@Valid @RequestBody ExpenseRequest r) { return ApiResponse.ok(service.saveExpense(null, r, null)); }

    @PutMapping("/expenses/{id}") @PreAuthorize("hasAuthority('EXPENSE_WRITE')")
    ApiResponse<UUID> update(@PathVariable UUID id, @Valid @RequestBody ExpenseRequest r) { return ApiResponse.ok(service.saveExpense(id, r, null)); }

    @DeleteMapping("/expenses/{id}") @PreAuthorize("hasAuthority('EXPENSE_WRITE')")
    ApiResponse<Void> delete(@PathVariable UUID id) { service.deleteExpense(id); return ApiResponse.ok(null); }
}
