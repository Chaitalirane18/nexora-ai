package com.nexora.document;

import com.nexora.common.AppProps;
import com.nexora.common.TenantContext;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.openai.OpenAiEmbeddingModel;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** Chunking, embedding and organization-scoped vector search. */
@Service
public class RagService {
    public record Hit(UUID documentId, String filename, String content, double score) {}

    static final int DIM = 1536;
    private static final int CHUNK = 900, OVERLAP = 150;

    private final JdbcTemplate jdbc;
    private final EmbeddingModel model;
    private final String modelName;

    public RagService(JdbcTemplate jdbc, AppProps props) {
        this.jdbc = jdbc;
        AppProps.Embedding cfg = props.embedding();
        switch (cfg.provider().toLowerCase(Locale.ROOT)) {
            case "mock" -> {
                model = null;
                modelName = "mock-hash-v1";
            }
            case "openai" -> {
                if (cfg.apiKey().isBlank()) throw new IllegalStateException("EMBEDDING_API_KEY is required when EMBEDDING_PROVIDER=openai");
                model = OpenAiEmbeddingModel.builder().apiKey(cfg.apiKey()).baseUrl(cfg.baseUrl().isBlank() ? null : cfg.baseUrl())
                        .modelName(cfg.model()).dimensions(DIM).build();
                modelName = cfg.model();
            }
            default -> throw new IllegalStateException("EMBEDDING_PROVIDER must be one of: mock, openai");
        }
    }

    public static List<String> chunk(String text) {
        String clean = text.replace("\u0000", "").replaceAll("[ \\t]+", " ").trim();
        List<String> out = new ArrayList<>();
        int start = 0;
        while (start < clean.length()) {
            int end = Math.min(clean.length(), start + CHUNK);
            if (end < clean.length()) {
                // Prefer to break at a paragraph, line or sentence boundary.
                for (String sep : List.of("\n\n", "\n", ". ")) {
                    int at = clean.lastIndexOf(sep, end);
                    if (at > start + CHUNK / 2) { end = at + sep.length(); break; }
                }
            }
            String piece = clean.substring(start, end).trim();
            if (!piece.isEmpty()) out.add(piece);
            if (end == clean.length()) break;
            start = end - OVERLAP;
        }
        return out;
    }

    float[] embed(String text) {
        if (model != null) return model.embed(text).content().vector();
        // Demo embedding: hashed bag of words. Matches on shared vocabulary only; it has no semantic understanding.
        float[] v = new float[DIM];
        for (String w : text.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")) {
            if (w.length() > 2) v[Math.floorMod(w.hashCode(), DIM)] += 1;
        }
        double norm = 0;
        for (float x : v) norm += x * x;
        if (norm == 0) { v[0] = 1; return v; }
        float n = (float) Math.sqrt(norm);
        for (int i = 0; i < DIM; i++) v[i] /= n;
        return v;
    }

    private static String literal(float[] v) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < v.length; i++) { if (i > 0) sb.append(','); sb.append(v[i]); }
        return sb.append(']').toString();
    }

    public void index(UUID documentId, String text) {
        UUID org = TenantContext.orgId();
        List<String> chunks = chunk(text);
        for (int i = 0; i < Math.min(chunks.size(), 400); i++) {
            jdbc.update("INSERT INTO document_chunks(id, organization_id, document_id, chunk_index, content, embedding, embedding_model) VALUES (gen_random_uuid(),?,?,?,?,?::vector,?)",
                    org, documentId, i, chunks.get(i), literal(embed(chunks.get(i))), modelName);
        }
    }

    public List<Hit> search(String query, int limit) {
        String q = literal(embed(query));
        return jdbc.query("""
                SELECT d.id, d.filename, c.content, 1 - (c.embedding <=> ?::vector) AS score
                FROM document_chunks c JOIN documents d ON d.id = c.document_id AND d.organization_id = c.organization_id
                WHERE c.organization_id = ? AND c.embedding_model = ?
                ORDER BY c.embedding <=> ?::vector LIMIT ?""",
                (rs, i) -> new Hit(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getDouble(4)),
                q, TenantContext.orgId(), modelName, q, limit);
    }
}
