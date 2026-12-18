package com.nexora.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexora.common.ApiException;
import java.time.LocalDate;
import java.util.*;
import java.util.function.Consumer;

/** Demo mode: a keyword router over the same authorized tools. It is not a language model and says so. */
class MockAiProvider implements AiProvider {
    static final String NOTICE = "Demo mode: no language model is configured. This reply was assembled by a rule-based router from live query results.";
    private final BusinessTools tools;
    private final ObjectMapper json;

    MockAiProvider(BusinessTools tools, ObjectMapper json) {
        this.tools = tools;
        this.json = json;
    }

    public String label() { return "demo (no model)"; }
    public boolean mock() { return true; }

    static String route(String question) {
        String q = question.toLowerCase(Locale.ROOT);
        if (has(q, "why", "decrease", "drop", "declin")) return "sales_change_drivers";
        if (has(q, "compare", "last month")) return "compare_sales";
        if (has(q, "stock", "inventory")) return "low_stock_products";
        if (has(q, "outstanding", "owe", "unpaid")) return "outstanding_customers";
        if (has(q, "pending")) return "pending_purchase_orders";
        if (has(q, "supplier", "vendor")) return "supplier_purchase_volume";
        if (has(q, "top", "best", "performing")) return "top_products";
        if (has(q, "revenue", "profit", "expense", "earn")) return "revenue_summary";
        if (has(q, "document", "contract", "policy", "file", "invoice", "say")) return "search_documents";
        return null;
    }

    private static boolean has(String q, String... words) {
        return Arrays.stream(words).anyMatch(q::contains);
    }

    public String chat(List<Turn> history, Consumer<ToolResult> onResult, Consumer<String> onToken) {
        String question = history.getLast().content();
        String tool = route(question);
        StringBuilder out = new StringBuilder(NOTICE).append("\n\n");
        if (tool == null) {
            out.append("I can answer questions about revenue, sales comparisons, low stock, outstanding payments, supplier volume, top products, pending purchase orders and uploaded documents. Try one of the suggested questions.");
        } else {
            try {
                var args = json.createObjectNode().put("query", question);
                if (tool.equals("top_products")) args.put("from", LocalDate.now().minusDays(90).toString());
                ToolResult r = tools.execute(tool, args);
                onResult.accept(r);
                if (r.rows().isEmpty()) out.append("No matching records were found for ").append(r.title()).append('.');
                else {
                    out.append(r.title()).append("\n\n");
                    List<Object> first = r.rows().getFirst();
                    for (int i = 0; i < r.columns().size(); i++) out.append("- ").append(r.columns().get(i)).append(": ").append(first.get(i) == null ? "-" : first.get(i)).append('\n');
                    if (r.rows().size() > 1) out.append("\nShowing the first of ").append(r.rows().size()).append(" rows; the full result is in the table below.");
                }
            } catch (ApiException e) {
                out.append(e.getMessage()).append('.');
            }
        }
        String text = out.toString();
        for (String word : text.split("(?<= )")) onToken.accept(word);
        return text;
    }

    public String complete(String system, String user) {
        throw new IllegalStateException("No language model is configured");
    }
}
