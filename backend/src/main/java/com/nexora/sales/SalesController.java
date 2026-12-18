package com.nexora.sales;

import com.nexora.common.ApiResponse;
import com.nexora.common.Exporter;
import com.nexora.common.PageResponse;
import com.nexora.sales.SalesDtos.*;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class SalesController {
    private static final String READ = "hasAuthority('SALES_READ')", WRITE = "hasAuthority('SALES_WRITE')";
    private final SalesService service;

    @GetMapping("/sales-orders") @PreAuthorize(READ)
    ApiResponse<PageResponse<Map<String, Object>>> list(@RequestParam(required = false) String q, @RequestParam(required = false) String status,
            @RequestParam(required = false) UUID customerId, @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(service.list(q, status, customerId, from, to, page, size));
    }

    @GetMapping("/sales-orders/{id}") @PreAuthorize(READ)
    ApiResponse<OrderResponse> get(@PathVariable UUID id) { return ApiResponse.ok(service.get(id)); }

    @PostMapping("/sales-orders") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(WRITE)
    ApiResponse<OrderResponse> create(@Valid @RequestBody OrderRequest r) { return ApiResponse.ok(service.save(null, r)); }

    @PutMapping("/sales-orders/{id}") @PreAuthorize(WRITE)
    ApiResponse<OrderResponse> update(@PathVariable UUID id, @Valid @RequestBody OrderRequest r) { return ApiResponse.ok(service.save(id, r)); }

    @PostMapping("/sales-orders/{id}/confirm") @PreAuthorize(WRITE)
    ApiResponse<OrderResponse> confirm(@PathVariable UUID id) { return ApiResponse.ok(service.confirm(id)); }

    @PostMapping("/sales-orders/{id}/cancel") @PreAuthorize(WRITE)
    ApiResponse<OrderResponse> cancel(@PathVariable UUID id) { return ApiResponse.ok(service.cancel(id)); }

    @PostMapping("/sales-orders/{id}/invoice") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(WRITE)
    ApiResponse<OrderResponse> invoice(@PathVariable UUID id, @Valid @RequestBody InvoiceRequest r) { return ApiResponse.ok(service.createInvoice(id, r.dueInDays())); }

    @GetMapping("/invoices") @PreAuthorize(READ)
    ApiResponse<PageResponse<Map<String, Object>>> invoices(@RequestParam(required = false) String q, @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "false") boolean outstanding, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(service.listInvoices(q, status, outstanding, page, size));
    }

    @GetMapping("/invoices/{id}/pdf") @PreAuthorize(READ)
    ResponseEntity<byte[]> pdf(@PathVariable UUID id) { return Exporter.file(service.invoicePdf(id), "invoice-" + id + ".pdf", MediaType.APPLICATION_PDF); }
}
