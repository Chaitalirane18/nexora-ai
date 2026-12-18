package com.nexora.analytics;

import com.nexora.common.*;
import java.time.LocalDate;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class AnalyticsController {
    private final DashboardService dashboard;
    private final ReportService reports;

    @GetMapping("/dashboard") @PreAuthorize("hasAuthority('DASHBOARD_READ')")
    ApiResponse<Map<String, Object>> dashboard(@RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to) {
        return ApiResponse.ok(dashboard.dashboard(DateRange.of(from, to)));
    }

    @GetMapping("/dashboard/export") @PreAuthorize("hasAuthority('DASHBOARD_READ')")
    ResponseEntity<byte[]> exportDashboard(@RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to,
            @RequestParam(defaultValue = "csv") String format) {
        Map<String, Object> d = dashboard.dashboard(DateRange.of(from, to));
        List<List<Object>> rows = new ArrayList<>();
        ((Map<?, ?>) d.get("kpis")).forEach((k, v) -> rows.add(Arrays.asList(k, v)));
        ((Map<?, ?>) d.get("indicators")).forEach((k, v) -> rows.add(Arrays.asList(k, v == null ? "n/a" : v)));
        List<String> headers = List.of("Metric", "Value");
        return "pdf".equals(format) ? Exporter.pdf("dashboard", "Executive dashboard  " + d.get("from") + " to " + d.get("to"), headers, rows)
                : Exporter.csv("dashboard", headers, rows);
    }

    @GetMapping("/reports/{type}") @PreAuthorize("hasAuthority('REPORT_READ')")
    Object report(@PathVariable String type, @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) String q, @RequestParam(defaultValue = "json") String format) {
        ReportService.Report r = reports.run(type, DateRange.of(from, to), q);
        return switch (format) {
            case "csv" -> Exporter.csv(type + "-report", r.columns(), r.rows());
            case "pdf" -> Exporter.pdf(type + "-report", r.title(), r.columns(), r.rows());
            default -> ApiResponse.ok(r);
        };
    }
}
