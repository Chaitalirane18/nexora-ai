package com.nexora.workflow;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.IntegrationTest;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class WorkflowTest extends IntegrationTest {
    @Autowired WorkflowEngine engine;
    String t;
    UUID product, warehouse;

    @BeforeEach
    void setUp() throws Exception {
        t = newOrg();
        product = product(t, supplier(t), 20);
        warehouse = warehouse(t);
    }

    private static Map<String, Object> node(String key, String type, Map<String, Object> config) {
        return Map.of("key", key, "type", type, "config", config, "x", 0, "y", 0);
    }

    private static Map<String, Object> edge(String from, String to) {
        return Map.of("source", from, "target", to);
    }

    private UUID linear(String event, Map<String, Object> middle) throws Exception {
        return post(t, "/workflows", Map.of("name", "test", "nodes", List.of(node("start", "TRIGGER", Map.of("event", event)), middle, node("end", "END", Map.of())),
                "edges", List.of(edge("start", middle.get("key").toString()), edge(middle.get("key").toString(), "end")))).id();
    }

    private String status(UUID workflow) throws Exception {
        return get(t, "/workflows/executions?workflowId=" + workflow).data().path(0).path("status").asText();
    }

    @Test
    void lowStockCreatesADraftPurchaseOrderAfterApproval() throws Exception {
        UUID id = linear("STOCK_CHANGED", node("po", "ACTION", Map.of("action", "CREATE_DRAFT_PURCHASE_ORDER")));
        assertThat(post(t, "/workflows/" + id + "/activate", null).status()).isEqualTo(200);
        adjust(t, product, warehouse, 4);
        engine.poll();
        assertThat(status(id)).isEqualTo("COMPLETED");
        var orders = get(t, "/purchase-orders").data();
        assertThat(orders.path("totalItems").asInt()).isEqualTo(1);
        assertThat(orders.path("items").get(0).path("status").asText()).isEqualTo("DRAFT");
    }

    @Test
    void unapprovedAiWorkflowNeverRuns() throws Exception {
        UUID id = post(t, "/workflows?ai=true", Map.of("name", "ai", "nodes", List.of(node("start", "TRIGGER", Map.of("event", "STOCK_CHANGED")),
                        node("po", "ACTION", Map.of("action", "CREATE_DRAFT_PURCHASE_ORDER")), node("end", "END", Map.of())),
                "edges", List.of(edge("start", "po"), edge("po", "end")))).id();
        adjust(t, product, warehouse, 4);
        engine.poll();
        assertThat(get(t, "/workflows/executions?workflowId=" + id).data()).isEmpty();
        assertThat(get(t, "/purchase-orders").data().path("totalItems").asInt()).isZero();
        assertThat(post(t, "/workflows/" + id + "/run", Map.of()).status()).isEqualTo(409);
    }

    @Test
    void editingAnActiveWorkflowRevokesItsApproval() throws Exception {
        UUID id = linear("MANUAL", node("n", "NOTIFICATION", Map.of("role", "ORGANIZATION_ADMIN", "message", "hi")));
        post(t, "/workflows/" + id + "/activate", null);
        var res = put(t, "/workflows/" + id, Map.of("name", "changed", "nodes", List.of(node("start", "TRIGGER", Map.of("event", "MANUAL")), node("end", "END", Map.of())), "edges", List.of(edge("start", "end"))));
        assertThat(res.data().path("status").asText()).isEqualTo("DRAFT");
    }

    @Test
    void approvalNodePausesUntilAManagerDecides() throws Exception {
        UUID id = linear("MANUAL", node("gate", "APPROVAL", Map.of("message", "ok?")));
        post(t, "/workflows/" + id + "/activate", null);
        post(t, "/workflows/" + id + "/run", Map.of());
        engine.poll();
        assertThat(status(id)).isEqualTo("WAITING_APPROVAL");
        String exec = get(t, "/workflows/executions?workflowId=" + id).data().get(0).path("id").asText();
        assertThat(post(t, "/workflows/executions/" + exec + "/approve", null).status()).isEqualTo(200);
        engine.poll();
        assertThat(status(id)).isEqualTo("COMPLETED");
    }

    @Test
    void failuresAreRetriedThenMarkedFailedAndCanBeRetriedManually() throws Exception {
        UUID id = linear("MANUAL", node("po", "ACTION", Map.of("action", "CREATE_DRAFT_PURCHASE_ORDER")));
        post(t, "/workflows/" + id + "/activate", null);
        post(t, "/workflows/" + id + "/run", Map.of());
        for (int i = 0; i < 3; i++) {
            jdbc.update("UPDATE workflow_executions SET next_run_at = now() WHERE workflow_id = ?", id);
            engine.poll();
        }
        assertThat(status(id)).isEqualTo("FAILED");
        assertThat(get(t, "/notifications").data().path("items").toString()).contains("WORKFLOW_FAILURE");
        String exec = get(t, "/workflows/executions?workflowId=" + id).data().get(0).path("id").asText();
        assertThat(post(t, "/workflows/executions/" + exec + "/retry", null).status()).isEqualTo(200);
        assertThat(status(id)).isEqualTo("PENDING");
    }

    @Test
    void invalidWorkflowCannotBeActivated() throws Exception {
        UUID id = post(t, "/workflows", Map.of("name", "broken", "nodes", List.of(node("start", "TRIGGER", Map.of("event", "MANUAL"))), "edges", List.of())).id();
        assertThat(post(t, "/workflows/" + id + "/activate", null).status()).isEqualTo(400);
    }

    @Test
    void loopsAreDetected() {
        var d = new WorkflowDtos.Definition("loop", null, List.of(
                new WorkflowDtos.Node("t", "TRIGGER", Map.of("event", "MANUAL"), 0, 0),
                new WorkflowDtos.Node("a", "DELAY", Map.of("minutes", 1), 0, 0),
                new WorkflowDtos.Node("b", "DELAY", Map.of("minutes", 1), 0, 0)),
                List.of(new WorkflowDtos.Edge("t", "a", null), new WorkflowDtos.Edge("a", "b", null), new WorkflowDtos.Edge("b", "a", null)));
        assertThat(WorkflowValidator.validate(d)).contains("Workflows cannot contain loops");
    }

    @Test
    void conditionComparisons() {
        assertThat(WorkflowEngine.evaluate(5, "lt", "10")).isTrue();
        assertThat(WorkflowEngine.evaluate(true, "eq", "true")).isTrue();
        assertThat(WorkflowEngine.evaluate("100.50", "gte", 100.5)).isTrue();
    }
}
