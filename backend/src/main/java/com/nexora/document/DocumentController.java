package com.nexora.document;

import com.nexora.common.ApiResponse;
import com.nexora.common.Exporter;
import com.nexora.common.PageResponse;
import com.nexora.finance.FinanceController.ExpenseRequest;
import jakarta.validation.Valid;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/documents")
@RequiredArgsConstructor
public class DocumentController {
    private static final String READ = "hasAuthority('DOCUMENT_READ')", WRITE = "hasAuthority('DOCUMENT_WRITE')";
    private final DocumentService service;
    private final RagService rag;

    @GetMapping @PreAuthorize(READ)
    ApiResponse<PageResponse<Map<String, Object>>> list(@RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(service.list(q, page, size));
    }

    @GetMapping("/search") @PreAuthorize(READ)
    ApiResponse<List<RagService.Hit>> search(@RequestParam String q) { return ApiResponse.ok(rag.search(q, 8)); }

    @GetMapping("/{id}") @PreAuthorize(READ)
    ApiResponse<Map<String, Object>> get(@PathVariable UUID id) { return ApiResponse.ok(service.get(id)); }

    @GetMapping("/{id}/file") @PreAuthorize(READ)
    ResponseEntity<byte[]> file(@PathVariable UUID id) {
        DocumentService.Download d = service.download(id);
        return Exporter.file(d.bytes(), d.filename(), MediaType.parseMediaType(d.contentType()));
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE) @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(WRITE)
    ApiResponse<UUID> upload(@RequestPart("file") MultipartFile file, @RequestParam(defaultValue = "BUSINESS_DOCUMENT") String docType) throws IOException {
        return ApiResponse.ok(service.upload(file.getOriginalFilename(), file.getBytes(), docType));
    }

    @PostMapping("/{id}/expense") @ResponseStatus(HttpStatus.CREATED) @PreAuthorize("hasAuthority('EXPENSE_WRITE')")
    ApiResponse<UUID> expense(@PathVariable UUID id, @Valid @RequestBody ExpenseRequest r) { return ApiResponse.ok(service.createExpense(id, r)); }

    @DeleteMapping("/{id}") @PreAuthorize(WRITE)
    ApiResponse<Void> delete(@PathVariable UUID id) { service.delete(id); return ApiResponse.ok(null); }
}
