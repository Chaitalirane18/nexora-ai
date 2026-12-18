package com.nexora.document;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexora.auth.Tokens;
import com.nexora.common.*;
import com.nexora.finance.FinanceController.ExpenseRequest;
import com.nexora.finance.FinanceService;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentService {
    public record Download(String filename, String contentType, byte[] bytes) {}

    static final Set<String> TYPES = Set.of("INVOICE", "PURCHASE_ORDER", "BUSINESS_DOCUMENT", "CSV");

    private final JdbcTemplate jdbc;
    private final SqlPages pages;
    private final TextExtractor texts;
    private final FieldExtractor fields;
    private final RagService rag;
    private final FinanceService finance;
    private final AuditService audit;
    private final AppProps props;
    private final ObjectMapper json;
    private final TransactionTemplate tx;

    public UUID upload(String originalName, byte[] data, String docType) {
        if (!TYPES.contains(docType)) throw ApiException.bad("Unknown document type");
        String filename = Path.of(originalName == null ? "file" : originalName.replace('\\', '/')).getFileName().toString();
        if (filename.length() > 255) throw ApiException.bad("File name is too long");
        TextExtractor.FileType type = TextExtractor.detect(filename, data);
        UUID org = TenantContext.orgId(), id = UUID.randomUUID();
        // The storage path is built only from server-generated values; the client's file name is never used in it.
        String key = org + "/" + id + "." + type.extension();

        String text = "", status = "PROCESSED", note = null;
        FieldExtractor.Result result;
        try {
            TextExtractor.Extracted e = texts.extract(type, data);
            text = e.text().replace("\u0000", "");
            note = e.note();
            result = fields.extract(text, docType);
        } catch (IOException | RuntimeException e) {
            log.warn("Text extraction failed for document {}: {}", id, e.toString());
            status = "FAILED";
            result = new FieldExtractor.Result(Map.of(), e instanceof IOException ? e.getMessage() : "The file could not be read", "none");
        }
        Map<String, Object> extraction = new LinkedHashMap<>(result.extraction());
        if (note != null) extraction.put("note", note);

        String sha = Tokens.sha256(data);
        Object invoiceNo = extraction.get("fields") instanceof Map<?, ?> f ? f.get("invoiceNumber") : null;
        List<UUID> dupes = jdbc.queryForList("""
                SELECT id FROM documents WHERE organization_id = ? AND (sha256 = ?
                  OR (?::text IS NOT NULL AND extraction->'fields'->>'invoiceNumber' = ?::text)) ORDER BY created_at LIMIT 1""",
                UUID.class, org, sha, str(invoiceNo), str(invoiceNo));

        Path file = path(key);
        try {
            Files.createDirectories(file.getParent());
            Files.write(file, data);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        String finalText = text, finalStatus = status;
        FieldExtractor.Result finalResult = result;
        try {
            tx.executeWithoutResult(s -> {
                jdbc.update("""
                        INSERT INTO documents(id, organization_id, filename, content_type, size_bytes, sha256, storage_key, status, doc_type, extracted_text, summary, extraction, extraction_method, duplicate_of, uploaded_by)
                        VALUES (?,?,?,?,?,?,?,?,?,?,?,?::jsonb,?,?,?)""", id, org, filename, type.contentType(), (long) data.length, sha, key, finalStatus, docType,
                        finalText, finalResult.summary(), write(extraction), finalResult.method(), dupes.isEmpty() ? null : dupes.getFirst(), TenantContext.userId());
                if (!finalText.isBlank()) rag.index(id, finalText);
                audit.log("DOCUMENT_UPLOADED", "Document", id, filename);
            });
        } catch (RuntimeException e) {
            try { Files.deleteIfExists(file); } catch (IOException ignored) { log.warn("Orphaned upload left at {}", file); }
            throw e;
        }
        return id;
    }

    public PageResponse<Map<String, Object>> list(String q, int page, int size) {
        List<Object> params = new ArrayList<>(List.of(TenantContext.orgId()));
        String from = "FROM documents WHERE organization_id = ?";
        if (q != null && !q.isBlank()) {
            from += " AND (filename ILIKE ? OR extracted_text ILIKE ?)";
            params.add(SqlPages.like(q));
            params.add(SqlPages.like(q));
        }
        return pages.query("""
                id, filename, content_type AS "contentType", size_bytes AS "sizeBytes", status, doc_type AS "docType",
                duplicate_of AS "duplicateOf", created_at AS "createdAt\"""", from, "created_at DESC, id", params, page, size);
    }

    public Map<String, Object> get(UUID id) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id, filename, content_type AS "contentType", size_bytes AS "sizeBytes", status, doc_type AS "docType", summary,
                  extracted_text AS text, extraction::text AS extraction, extraction_method AS "extractionMethod", duplicate_of AS "duplicateOf", created_at AS "createdAt"
                FROM documents WHERE id = ? AND organization_id = ?""", id, TenantContext.orgId());
        if (rows.isEmpty()) throw ApiException.notFound("Document");
        Map<String, Object> out = new LinkedHashMap<>(rows.getFirst());
        try {
            out.put("extraction", json.readValue((String) out.get("extraction"), new TypeReference<Map<String, Object>>() {}));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
        return out;
    }

    public Download download(UUID id) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT filename, content_type, storage_key FROM documents WHERE id = ? AND organization_id = ?", id, TenantContext.orgId());
        if (rows.isEmpty()) throw ApiException.notFound("Document");
        Map<String, Object> d = rows.getFirst();
        try {
            return new Download((String) d.get("filename"), (String) d.get("content_type"), Files.readAllBytes(path((String) d.get("storage_key"))));
        } catch (IOException e) {
            throw ApiException.notFound("Document file");
        }
    }

    public void delete(UUID id) {
        List<String> keys = jdbc.queryForList("DELETE FROM documents WHERE id = ? AND organization_id = ? RETURNING storage_key", String.class, id, TenantContext.orgId());
        if (keys.isEmpty()) throw ApiException.notFound("Document");
        try { Files.deleteIfExists(path(keys.getFirst())); } catch (IOException e) { log.warn("Could not delete stored file {}", keys.getFirst()); }
        audit.log("DOCUMENT_DELETED", "Document", id, null);
    }

    /** Creates an expense from values the user has reviewed and submitted; extracted values are never booked directly. */
    @Transactional
    public UUID createExpense(UUID documentId, ExpenseRequest reviewed) {
        get(documentId);
        if (jdbc.queryForObject("SELECT count(*) FROM expenses WHERE document_id = ? AND organization_id = ?", Long.class, documentId, TenantContext.orgId()) > 0)
            throw ApiException.conflict("An expense has already been created from this document");
        return finance.saveExpense(null, reviewed, documentId);
    }

    private Path path(String key) {
        return Path.of(props.storageDir()).resolve(key);
    }

    private static String str(Object o) { return o == null || o.toString().isBlank() ? null : o.toString(); }

    private String write(Object o) {
        try { return json.writeValueAsString(o); } catch (JsonProcessingException e) { throw new IllegalStateException(e); }
    }
}
