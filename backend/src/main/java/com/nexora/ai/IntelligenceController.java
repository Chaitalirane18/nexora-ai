package com.nexora.ai;

import com.nexora.common.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class IntelligenceController {
    private final IntelligenceService service;

    record StatusUpdate(@NotBlank @Pattern(regexp = "OPEN|INVESTIGATING|DISMISSED|RESOLVED") String status) {}

    @GetMapping("/forecast/products/{id}")
    @PreAuthorize("hasAuthority('FORECAST_READ')")
    ApiResponse<Map<String, Object>> forecast(@PathVariable UUID id, @RequestParam(defaultValue = "4") int weeks) {
        return ApiResponse.ok(service.forecast(id, weeks));
    }

    @GetMapping("/anomalies")
    @PreAuthorize("hasAuthority('ANOMALY_READ')")
    ApiResponse<List<Map<String, Object>>> list() { return ApiResponse.ok(service.anomalies()); }

    @PostMapping("/anomalies/scan")
    @PreAuthorize("hasAuthority('ANOMALY_READ')")
    ApiResponse<Integer> scan() { return ApiResponse.ok(service.scan()); }

    @PutMapping("/anomalies/{id}")
    @PreAuthorize("hasAuthority('ANOMALY_READ')")
    ApiResponse<Void> update(@PathVariable UUID id, @Valid @RequestBody StatusUpdate r) {
        service.setStatus(id, r.status());
        return ApiResponse.ok(null);
    }
}
