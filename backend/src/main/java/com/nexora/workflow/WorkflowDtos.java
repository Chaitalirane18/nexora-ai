package com.nexora.workflow;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class WorkflowDtos {
    private WorkflowDtos() {}

    public record Node(@NotBlank @Size(max = 80) String key, @NotBlank String type, Map<String, Object> config, double x, double y) {}
    public record Edge(@NotBlank String source, @NotBlank String target, String branch) {}
    public record Definition(@NotBlank @Size(max = 160) String name, @Size(max = 1000) String description,
            @NotNull @Size(max = 100) @Valid List<Node> nodes, @NotNull @Size(max = 200) @Valid List<Edge> edges) {}
    public record Workflow(UUID id, String name, String description, String status, String source, Instant updatedAt, List<Node> nodes, List<Edge> edges) {}
    public record Execution(UUID id, UUID workflowId, String workflow, String status, String currentNode, int attempts, String error,
            Map<String, Object> context, List<Map<String, Object>> log, Instant createdAt, Instant updatedAt) {}
    public record Proposal(Definition definition, List<String> errors, String provider, boolean mock) {}
    public record CopilotRequest(@NotBlank @Size(max = 2000) String prompt) {}
}
