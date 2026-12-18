package com.nexora.workflow;

import com.nexora.workflow.WorkflowDtos.*;
import java.util.*;

/** Structural and semantic checks applied to every workflow, whether drawn by a person or proposed by AI. */
public final class WorkflowValidator {
    static final Set<String> EVENTS = Set.of("STOCK_CHANGED", "SALES_ORDER_CONFIRMED", "PURCHASE_ORDER_SUBMITTED", "INVOICE_CREATED", "MANUAL");
    static final Set<String> ACTIONS = Set.of("CREATE_DRAFT_PURCHASE_ORDER");
    static final Set<String> OPERATORS = Set.of("eq", "neq", "gt", "gte", "lt", "lte");
    static final Set<String> ROLES = Set.of("ORGANIZATION_ADMIN", "MANAGER", "EMPLOYEE");

    private WorkflowValidator() {}

    public static List<String> validate(Definition d) {
        List<String> errors = new ArrayList<>();
        Map<String, Node> nodes = new LinkedHashMap<>();
        for (Node n : d.nodes()) {
            if (nodes.put(n.key(), n) != null) errors.add("Duplicate node key: " + n.key());
            Map<String, Object> c = n.config() == null ? Map.of() : n.config();
            switch (String.valueOf(n.type())) {
                case "TRIGGER" -> require(errors, EVENTS.contains(str(c.get("event"))), "Trigger needs a supported event");
                case "CONDITION" -> {
                    require(errors, !str(c.get("field")).isBlank(), "Condition needs a field");
                    require(errors, OPERATORS.contains(str(c.get("operator"))), "Condition needs a valid operator");
                    require(errors, !str(c.get("value")).isBlank(), "Condition needs a comparison value");
                }
                case "ACTION" -> require(errors, ACTIONS.contains(str(c.get("action"))), "Action needs a supported action type");
                case "NOTIFICATION" -> {
                    require(errors, ROLES.contains(str(c.get("role"))), "Notification needs a recipient role");
                    require(errors, !str(c.get("message")).isBlank(), "Notification needs a message");
                }
                case "DELAY" -> require(errors, c.get("minutes") instanceof Number m && m.intValue() >= 1 && m.intValue() <= 43200, "Delay must be between 1 and 43200 minutes");
                case "AI_ANALYSIS" -> require(errors, !str(c.get("prompt")).isBlank(), "AI analysis needs a prompt");
                case "APPROVAL", "END" -> { }
                default -> errors.add("Unknown node type: " + n.type());
            }
        }
        List<Node> triggers = d.nodes().stream().filter(n -> "TRIGGER".equals(n.type())).toList();
        if (triggers.size() != 1) errors.add("A workflow needs exactly one trigger");

        Map<String, List<Edge>> out = new HashMap<>();
        for (Edge e : d.edges()) {
            if (!nodes.containsKey(e.source()) || !nodes.containsKey(e.target())) errors.add("A connection references a node that does not exist");
            else out.computeIfAbsent(e.source(), k -> new ArrayList<>()).add(e);
        }
        for (Node n : nodes.values()) {
            List<Edge> edges = out.getOrDefault(n.key(), List.of());
            switch (String.valueOf(n.type())) {
                case "END" -> require(errors, edges.isEmpty(), "End nodes cannot have outgoing connections");
                case "CONDITION" -> {
                    List<String> branches = edges.stream().map(e -> str(e.branch())).sorted().toList();
                    require(errors, branches.equals(List.of("false", "true")), "A condition needs exactly one 'true' and one 'false' connection");
                }
                default -> require(errors, edges.size() == 1, "'" + n.key() + "' needs exactly one outgoing connection");
            }
        }
        if (triggers.size() == 1) {
            Set<String> done = new HashSet<>();
            if (hasCycle(triggers.getFirst().key(), out, new HashSet<>(), done)) errors.add("Workflows cannot contain loops");
            else if (done.size() != nodes.size()) errors.add("Every node must be reachable from the trigger");
        }
        return errors.stream().distinct().toList();
    }

    private static boolean hasCycle(String key, Map<String, List<Edge>> out, Set<String> path, Set<String> done) {
        if (path.contains(key)) return true;
        if (done.contains(key)) return false;
        path.add(key);
        for (Edge e : out.getOrDefault(key, List.of())) if (hasCycle(e.target(), out, path, done)) return true;
        path.remove(key);
        done.add(key);
        return false;
    }

    private static void require(List<String> errors, boolean ok, String message) { if (!ok) errors.add(message); }
    static String str(Object o) { return o == null ? "" : o.toString(); }
}
