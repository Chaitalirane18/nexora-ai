package com.nexora.ai;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexora.ai.AiProvider.Turn;
import com.nexora.common.ApiException;
import com.nexora.common.TenantContext;
import java.io.IOException;
import java.util.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Slf4j
@Service
@RequiredArgsConstructor
public class ChatService {
    private final JdbcTemplate jdbc;
    private final AiProvider ai;
    private final ObjectMapper json;

    public Map<String, Object> status() {
        return Map.of("provider", ai.label(), "mock", ai.mock());
    }

    public List<Map<String, Object>> conversations() {
        return jdbc.queryForList("SELECT id, title, updated_at AS \"updatedAt\" FROM ai_conversations WHERE organization_id = ? AND user_id = ? ORDER BY updated_at DESC LIMIT 100", TenantContext.orgId(), TenantContext.userId());
    }

    public UUID create() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO ai_conversations(id, organization_id, user_id, title) VALUES (?,?,?,'New conversation')", id, TenantContext.orgId(), TenantContext.userId());
        return id;
    }

    private void requireOwn(UUID id) {
        if (jdbc.queryForObject("SELECT count(*) FROM ai_conversations WHERE id = ? AND organization_id = ? AND user_id = ?", Long.class, id, TenantContext.orgId(), TenantContext.userId()) == 0)
            throw ApiException.notFound("Conversation");
    }

    public List<Map<String, Object>> messages(UUID id) {
        requireOwn(id);
        return jdbc.query("SELECT id, role, content, results::text, provider FROM ai_messages WHERE conversation_id = ? ORDER BY created_at", (rs, i) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", rs.getObject(1, UUID.class));
            m.put("role", rs.getString(2));
            m.put("content", rs.getString(3));
            try { m.put("results", json.readValue(rs.getString(4), new TypeReference<List<Object>>() {})); } catch (JsonProcessingException e) { throw new IllegalStateException(e); }
            m.put("provider", rs.getString(5));
            return m;
        }, id);
    }

    public void delete(UUID id) {
        requireOwn(id);
        jdbc.update("DELETE FROM ai_conversations WHERE id = ?", id);
    }

    public SseEmitter ask(UUID id, String content) {
        requireOwn(id);
        TenantContext.Ctx ctx = TenantContext.require();
        jdbc.update("INSERT INTO ai_messages(id, organization_id, conversation_id, role, content) VALUES (gen_random_uuid(),?,?,'USER',?)", ctx.orgId(), id, content);
        jdbc.update("UPDATE ai_conversations SET updated_at = now(), title = CASE WHEN title = 'New conversation' THEN left(?, 80) ELSE title END WHERE id = ?", content, id);
        List<Turn> history = new ArrayList<>(jdbc.query("SELECT role, content FROM ai_messages WHERE conversation_id = ? ORDER BY created_at DESC LIMIT 12",
                (rs, i) -> new Turn("USER".equals(rs.getString(1)), rs.getString(2)), id));
        Collections.reverse(history);
        while (!history.isEmpty() && !history.getFirst().user()) history.removeFirst();

        SseEmitter emitter = new SseEmitter(180_000L);
        Thread.ofVirtual().start(() -> TenantContext.callAs(ctx, () -> {
            List<ToolResult> results = new ArrayList<>();
            try {
                String answer = ai.chat(history, r -> {
                    results.add(r);
                    send(emitter, "result", r);
                }, token -> send(emitter, "token", Map.of("text", token)));
                jdbc.update("INSERT INTO ai_messages(id, organization_id, conversation_id, role, content, results, provider) VALUES (gen_random_uuid(),?,?,'ASSISTANT',?,?::jsonb,?)",
                        ctx.orgId(), id, answer, json.writeValueAsString(results), ai.label());
                send(emitter, "done", Map.of("provider", ai.label()));
            } catch (Exception e) {
                log.warn("AI request failed: {}", e.toString());
                send(emitter, "error", Map.of("message", "The assistant could not complete this request. Please try again."));
            }
            emitter.complete();
            return null;
        }));
        return emitter;
    }

    private void send(SseEmitter emitter, String event, Object data) {
        try {
            emitter.send(SseEmitter.event().name(event).data(json.writeValueAsString(data)));
        } catch (IOException | IllegalStateException e) {
            // The browser disconnected. Keep going so the answer is still saved to the conversation.
        }
    }
}
