package com.nexora.workflow;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexora.common.*;
import com.nexora.events.DomainEvent;
import com.nexora.workflow.WorkflowDtos.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;

@Service
@RequiredArgsConstructor
public class WorkflowService {
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final AuditService audit;

    private UUID org() { return TenantContext.orgId(); }

    public List<Workflow> list() {
        return jdbc.queryForList("SELECT id FROM workflows WHERE organization_id = ? ORDER BY updated_at DESC", UUID.class, org()).stream().map(this::get).toList();
    }

    public Workflow get(UUID id) {
        List<Node> nodes = jdbc.query("SELECT node_key, type, config::text, position_x, position_y FROM workflow_nodes WHERE workflow_id = ? AND organization_id = ?",
                (rs, i) -> new Node(rs.getString(1), rs.getString(2), readMap(rs.getString(3)), rs.getDouble(4), rs.getDouble(5)), id, org());
        List<Edge> edges = jdbc.query("SELECT source_key, target_key, branch FROM workflow_edges WHERE workflow_id = ? AND organization_id = ?",
                (rs, i) -> new Edge(rs.getString(1), rs.getString(2), rs.getString(3)), id, org());
        return jdbc.query("SELECT name, description, status, source, updated_at FROM workflows WHERE id = ? AND organization_id = ?",
                (rs, i) -> new Workflow(id, rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getTimestamp(5).toInstant(), nodes, edges), id, org())
                .stream().findFirst().orElseThrow(() -> ApiException.notFound("Workflow"));
    }

    /** New and edited workflows are always DRAFT: any change invalidates an earlier approval. */
    @Transactional
    public Workflow save(UUID id, Definition d, String source) {
        List<String> keys = d.nodes().stream().map(Node::key).toList();
        if (new HashSet<>(keys).size() != keys.size() || d.edges().stream().anyMatch(e -> !keys.contains(e.source()) || !keys.contains(e.target())))
            throw ApiException.bad("Workflow contains duplicate nodes or dangling connections");
        if (id == null) {
            id = UUID.randomUUID();
            jdbc.update("INSERT INTO workflows(id, organization_id, name, description, status, source) VALUES (?,?,?,?,'DRAFT',?)", id, org(), d.name(), d.description(), source);
        } else {
            if (jdbc.update("UPDATE workflows SET name = ?, description = ?, status = 'DRAFT', approved_by = NULL, approved_at = NULL, updated_at = now() WHERE id = ? AND organization_id = ?", d.name(), d.description(), id, org()) == 0)
                throw ApiException.notFound("Workflow");
            jdbc.update("DELETE FROM workflow_nodes WHERE workflow_id = ? AND organization_id = ?", id, org());
        }
        for (Node n : d.nodes()) jdbc.update("INSERT INTO workflow_nodes(id, organization_id, workflow_id, node_key, type, config, position_x, position_y) VALUES (gen_random_uuid(),?,?,?,?,?::jsonb,?,?)",
                org(), id, n.key(), n.type(), write(n.config() == null ? Map.of() : n.config()), n.x(), n.y());
        for (Edge e : d.edges()) jdbc.update("INSERT INTO workflow_edges(id, organization_id, workflow_id, source_key, target_key, branch) VALUES (gen_random_uuid(),?,?,?,?,?)",
                org(), id, e.source(), e.target(), e.branch());
        audit.log("WORKFLOW_SAVED", "Workflow", id, d.name());
        return get(id);
    }

    @Transactional
    public Workflow activate(UUID id) {
        Workflow w = get(id);
        List<String> errors = WorkflowValidator.validate(new Definition(w.name(), w.description(), w.nodes(), w.edges()));
        if (!errors.isEmpty()) throw ApiException.bad(String.join(". ", errors));
        jdbc.update("UPDATE workflows SET status = 'ACTIVE', approved_by = ?, approved_at = now(), updated_at = now() WHERE id = ? AND organization_id = ?", TenantContext.userId(), id, org());
        audit.log("WORKFLOW_ACTIVATED", "Workflow", id, w.name());
        return get(id);
    }

    @Transactional
    public Workflow deactivate(UUID id) {
        if (jdbc.update("UPDATE workflows SET status = 'INACTIVE', updated_at = now() WHERE id = ? AND organization_id = ?", id, org()) == 0) throw ApiException.notFound("Workflow");
        audit.log("WORKFLOW_DEACTIVATED", "Workflow", id, null);
        return get(id);
    }

    @Transactional
    public void delete(UUID id) {
        if (jdbc.update("DELETE FROM workflows WHERE id = ? AND organization_id = ?", id, org()) == 0) throw ApiException.notFound("Workflow");
        audit.log("WORKFLOW_DELETED", "Workflow", id, null);
    }

    public UUID run(UUID id, Map<String, Object> context) {
        if (!"ACTIVE".equals(get(id).status())) throw ApiException.conflict("Only approved, active workflows can run");
        UUID exec = UUID.randomUUID();
        jdbc.update("INSERT INTO workflow_executions(id, organization_id, workflow_id, status, context) VALUES (?,?,?,'PENDING',?::jsonb)", exec, org(), id, write(context));
        audit.log("WORKFLOW_RUN_REQUESTED", "Workflow", id, null);
        return exec;
    }

    public List<Execution> executions(UUID workflowId) {
        return jdbc.query("""
                SELECT e.id, e.workflow_id, w.name, e.status, e.current_node, e.attempts, e.error, e.context::text, e.log::text, e.created_at, e.updated_at
                FROM workflow_executions e JOIN workflows w ON w.id = e.workflow_id
                WHERE e.organization_id = ? AND (?::uuid IS NULL OR e.workflow_id = ?::uuid) ORDER BY e.created_at DESC LIMIT 100""",
                (rs, i) -> new Execution(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getString(5), rs.getInt(6), rs.getString(7),
                        readMap(rs.getString(8)), readList(rs.getString(9)), rs.getTimestamp(10).toInstant(), rs.getTimestamp(11).toInstant()), org(), workflowId, workflowId);
    }

    @Transactional
    public void retry(UUID executionId) {
        if (jdbc.update("UPDATE workflow_executions SET status = 'PENDING', attempts = 0, error = NULL, next_run_at = now(), updated_at = now() WHERE id = ? AND organization_id = ? AND status = 'FAILED'", executionId, org()) == 0)
            throw ApiException.conflict("Only failed executions can be retried");
        audit.log("WORKFLOW_EXECUTION_RETRIED", "WorkflowExecution", executionId, null);
    }

    @Transactional
    public void decide(UUID executionId, boolean approve) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT workflow_id, current_node FROM workflow_executions WHERE id = ? AND organization_id = ? AND status = 'WAITING_APPROVAL' FOR UPDATE", executionId, org());
        if (rows.isEmpty()) throw ApiException.conflict("This execution is not waiting for approval");
        if (approve) {
            String next = get((UUID) rows.getFirst().get("workflow_id")).edges().stream()
                    .filter(e -> e.source().equals(rows.getFirst().get("current_node"))).map(Edge::target).findFirst().orElseThrow(() -> ApiException.conflict("Workflow definition has changed"));
            jdbc.update("UPDATE workflow_executions SET status = 'PENDING', current_node = ?, next_run_at = now(), updated_at = now() WHERE id = ?", next, executionId);
        } else {
            jdbc.update("UPDATE workflow_executions SET status = 'REJECTED', updated_at = now() WHERE id = ?", executionId);
        }
        audit.log(approve ? "WORKFLOW_STEP_APPROVED" : "WORKFLOW_STEP_REJECTED", "WorkflowExecution", executionId, null);
    }

    @TransactionalEventListener(fallbackExecution = true)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void enqueue(DomainEvent e) {
        String ctx = write(e.context());
        Object product = e.context().get("productId");
        jdbc.update("""
                INSERT INTO workflow_executions(id, organization_id, workflow_id, status, context)
                SELECT gen_random_uuid(), w.organization_id, w.id, 'PENDING', ?::jsonb FROM workflows w
                JOIN workflow_nodes n ON n.workflow_id = w.id AND n.type = 'TRIGGER' AND n.config->>'event' = ?
                WHERE w.organization_id = ? AND w.status = 'ACTIVE'
                  AND NOT EXISTS (SELECT 1 FROM workflow_executions x WHERE x.workflow_id = w.id AND ?::text IS NOT NULL
                      AND x.context->>'productId' = ?::text AND x.status IN ('PENDING','RUNNING','WAITING_DELAY','WAITING_APPROVAL'))""",
                ctx, e.type().name(), e.orgId(), product, product);
    }

    String write(Object o) {
        try { return json.writeValueAsString(o); } catch (JsonProcessingException ex) { throw new IllegalStateException(ex); }
    }
    Map<String, Object> readMap(String s) {
        try { return json.readValue(s, new TypeReference<>() {}); } catch (JsonProcessingException ex) { throw new IllegalStateException(ex); }
    }
    List<Map<String, Object>> readList(String s) {
        try { return json.readValue(s, new TypeReference<>() {}); } catch (JsonProcessingException ex) { throw new IllegalStateException(ex); }
    }
}
