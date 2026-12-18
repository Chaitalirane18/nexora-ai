package com.nexora.workflow;

import com.nexora.ai.Copilot;
import com.nexora.common.ApiResponse;
import com.nexora.workflow.WorkflowDtos.*;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/workflows")
@RequiredArgsConstructor
public class WorkflowController {
    private static final String READ = "hasAuthority('WORKFLOW_READ')", WRITE = "hasAuthority('WORKFLOW_WRITE')", APPROVE = "hasAuthority('WORKFLOW_APPROVE')";
    private final WorkflowService service;
    private final Copilot copilot;

    @GetMapping @PreAuthorize(READ)
    ApiResponse<List<Workflow>> list() { return ApiResponse.ok(service.list()); }

    @GetMapping("/{id}") @PreAuthorize(READ)
    ApiResponse<Workflow> get(@PathVariable UUID id) { return ApiResponse.ok(service.get(id)); }

    @PostMapping @ResponseStatus(HttpStatus.CREATED) @PreAuthorize(WRITE)
    ApiResponse<Workflow> create(@Valid @RequestBody Definition d, @RequestParam(defaultValue = "false") boolean ai) {
        return ApiResponse.ok(service.save(null, d, ai ? "AI" : "MANUAL"));
    }

    @PutMapping("/{id}") @PreAuthorize(WRITE)
    ApiResponse<Workflow> update(@PathVariable UUID id, @Valid @RequestBody Definition d) { return ApiResponse.ok(service.save(id, d, null)); }

    @PostMapping("/validate") @PreAuthorize(READ)
    ApiResponse<List<String>> validate(@Valid @RequestBody Definition d) { return ApiResponse.ok(WorkflowValidator.validate(d)); }

    @PostMapping("/copilot") @PreAuthorize(WRITE)
    ApiResponse<Proposal> propose(@Valid @RequestBody CopilotRequest r) { return ApiResponse.ok(copilot.propose(r.prompt())); }

    @PostMapping("/{id}/activate") @PreAuthorize(APPROVE)
    ApiResponse<Workflow> activate(@PathVariable UUID id) { return ApiResponse.ok(service.activate(id)); }

    @PostMapping("/{id}/deactivate") @PreAuthorize(APPROVE)
    ApiResponse<Workflow> deactivate(@PathVariable UUID id) { return ApiResponse.ok(service.deactivate(id)); }

    @DeleteMapping("/{id}") @PreAuthorize(WRITE)
    ApiResponse<Void> delete(@PathVariable UUID id) { service.delete(id); return ApiResponse.ok(null); }

    @PostMapping("/{id}/run") @ResponseStatus(HttpStatus.ACCEPTED) @PreAuthorize(WRITE)
    ApiResponse<UUID> run(@PathVariable UUID id, @RequestBody Map<String, Object> context) { return ApiResponse.ok(service.run(id, context)); }

    @GetMapping("/executions") @PreAuthorize(READ)
    ApiResponse<List<Execution>> executions(@RequestParam(required = false) UUID workflowId) { return ApiResponse.ok(service.executions(workflowId)); }

    @PostMapping("/executions/{id}/retry") @PreAuthorize(WRITE)
    ApiResponse<Void> retry(@PathVariable UUID id) { service.retry(id); return ApiResponse.ok(null); }

    @PostMapping("/executions/{id}/approve") @PreAuthorize(APPROVE)
    ApiResponse<Void> approve(@PathVariable UUID id) { service.decide(id, true); return ApiResponse.ok(null); }

    @PostMapping("/executions/{id}/reject") @PreAuthorize(APPROVE)
    ApiResponse<Void> reject(@PathVariable UUID id) { service.decide(id, false); return ApiResponse.ok(null); }
}
