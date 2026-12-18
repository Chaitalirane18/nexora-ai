package com.nexora.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexora.common.ApiException;
import com.nexora.workflow.WorkflowDtos.*;
import com.nexora.workflow.WorkflowValidator;
import java.io.IOException;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/** Turns a natural-language description into a workflow proposal. Proposals are never saved or run automatically. */
@Service
@RequiredArgsConstructor
public class Copilot {
    private final AiProvider ai;
    private final ObjectMapper json;

    private static final String SYSTEM = """
            Convert the user's request into a workflow definition. Reply with JSON only, no prose, shaped as:
            {"name": string, "description": string, "nodes": [{"key": string, "type": string, "config": object, "x": number, "y": number}], "edges": [{"source": key, "target": key, "branch": "true"|"false"|null}]}
            Node types and config:
            TRIGGER {event: STOCK_CHANGED | SALES_ORDER_CONFIRMED | PURCHASE_ORDER_SUBMITTED | INVOICE_CREATED | MANUAL}
            CONDITION {field, operator: eq|neq|gt|gte|lt|lte, value}. Has one "true" and one "false" edge.
              Fields for STOCK_CHANGED: quantity, minStock, belowMinimum, sku, productName. For order and invoice events: total, number.
            ACTION {action: CREATE_DRAFT_PURCHASE_ORDER} (STOCK_CHANGED only)
            NOTIFICATION {role: ORGANIZATION_ADMIN | MANAGER | EMPLOYEE, message} (message may use {{field}})
            APPROVAL {message}   DELAY {minutes}   AI_ANALYSIS {prompt}   END {}
            Rules: exactly one TRIGGER, no loops, every non-condition node except END has exactly one outgoing edge, every path ends at an END node.
            Lay nodes out top to bottom, 130 px apart. Use only the types, events and actions listed.""";

    public Proposal propose(String prompt) {
        Definition d = ai.mock() ? template(prompt) : generate(prompt);
        return new Proposal(d, WorkflowValidator.validate(d), ai.label(), ai.mock());
    }

    private Definition generate(String prompt) {
        String raw;
        try {
            raw = ai.complete(SYSTEM, prompt);
        } catch (RuntimeException e) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "AI_UNAVAILABLE", "The AI provider could not be reached. Try again shortly.");
        }
        int a = raw.indexOf('{'), b = raw.lastIndexOf('}');
        try {
            Definition d = json.readValue(a >= 0 && b > a ? raw.substring(a, b + 1) : raw, Definition.class);
            if (d.name() == null || d.nodes() == null || d.edges() == null) throw new IOException("incomplete");
            return d;
        } catch (IOException e) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "AI_INVALID_OUTPUT", "The model did not return a usable workflow. Try rephrasing the request.");
        }
    }

    /** Demo mode: recognises a few common phrasings and fills a fixed template. */
    static Definition template(String prompt) {
        String p = prompt.toLowerCase(Locale.ROOT);
        String event = p.contains("stock") || p.contains("inventory") ? "STOCK_CHANGED"
                : p.contains("invoice") ? "INVOICE_CREATED"
                : p.contains("purchase order is submitted") ? "PURCHASE_ORDER_SUBMITTED"
                : p.contains("sale") || p.contains("order") ? "SALES_ORDER_CONFIRMED" : "MANUAL";
        List<Node> nodes = new ArrayList<>();
        List<Edge> edges = new ArrayList<>();
        nodes.add(new Node("trigger", "TRIGGER", Map.of("event", event), 250, 0));
        String last = "trigger", branch = null;
        int y = 130;
        Matcher m = Pattern.compile("(?:above|over|exceeds|more than)\\s+\\D?([\\d,]+)").matcher(p);
        Map<String, Object> condition = event.equals("STOCK_CHANGED") ? Map.of("field", "belowMinimum", "operator", "eq", "value", "true")
                : m.find() ? Map.of("field", "total", "operator", "gt", "value", m.group(1).replace(",", "")) : null;
        if (condition != null) {
            nodes.add(new Node("check", "CONDITION", condition, 250, y));
            edges.add(new Edge(last, "check", null));
            nodes.add(new Node("skip", "END", Map.of(), 560, y + 130));
            edges.add(new Edge("check", "skip", "false"));
            last = "check";
            branch = "true";
            y += 130;
        }
        nodes.add(new Node("notify", "NOTIFICATION", Map.of("role", p.contains("admin") ? "ORGANIZATION_ADMIN" : "MANAGER",
                "message", event.equals("STOCK_CHANGED") ? "{{productName}} is at {{quantity}} units (minimum {{minStock}})." : "Workflow triggered by " + event + "."), 250, y));
        edges.add(new Edge(last, "notify", branch));
        last = "notify";
        y += 130;
        if (event.equals("STOCK_CHANGED") && p.contains("purchase order")) {
            nodes.add(new Node("draft_po", "ACTION", Map.of("action", "CREATE_DRAFT_PURCHASE_ORDER"), 250, y));
            edges.add(new Edge(last, "draft_po", null));
            last = "draft_po";
            y += 130;
        }
        nodes.add(new Node("end", "END", Map.of(), 250, y));
        edges.add(new Edge(last, "end", null));
        String name = prompt.length() > 70 ? prompt.substring(0, 70) + "..." : prompt;
        return new Definition(name, "Proposed in demo mode from: " + (prompt.length() > 900 ? prompt.substring(0, 900) : prompt), nodes, edges);
    }
}
