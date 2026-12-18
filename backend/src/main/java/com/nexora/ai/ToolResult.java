package com.nexora.ai;

import java.util.List;
import java.util.Map;

/** Verified data returned by a business tool: what the model explains and what the UI renders. */
public record ToolResult(String tool, String title, List<String> columns, List<List<Object>> rows,
        Map<String, Object> chart, String calculation, List<Map<String, String>> sources) {}
