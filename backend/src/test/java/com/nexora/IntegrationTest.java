package com.nexora;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/** Shared harness: the full application against a real PostgreSQL + pgvector, migrated by Flyway. */
@SpringBootTest(properties = {"nexora.rate-limit.ai-per-minute=100000", "nexora.rate-limit.auth-per-minute=100000",
        "nexora.workflow.poll-ms=3600000", "nexora.storage-dir=target/test-uploads"})
@AutoConfigureMockMvc
public abstract class IntegrationTest {
    static final PostgreSQLContainer<?> DB = new PostgreSQLContainer<>(DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres"));

    static {
        DB.start();
    }

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", DB::getJdbcUrl);
        r.add("spring.datasource.username", DB::getUsername);
        r.add("spring.datasource.password", DB::getPassword);
    }

    @Autowired protected MockMvc mvc;
    @Autowired protected ObjectMapper json;
    @Autowired protected JdbcTemplate jdbc;

    protected record Res(int status, JsonNode body) {
        public JsonNode data() { return body.path("data"); }
        public UUID id() { return UUID.fromString(data().path("id").asText()); }
    }

    protected Res call(String token, HttpMethod method, String path, Object body) throws Exception {
        var req = request(method, "/api/v1" + path);
        if (token != null) req.header("Authorization", "Bearer " + token);
        if (body != null) req.contentType(MediaType.APPLICATION_JSON).content(body instanceof String s ? s : json.writeValueAsString(body));
        var res = mvc.perform(req).andReturn().getResponse();
        String text = res.getContentAsString();
        return new Res(res.getStatus(), text.startsWith("{") ? json.readTree(text) : json.nullNode());
    }

    protected Res get(String token, String path) throws Exception { return call(token, HttpMethod.GET, path, null); }
    protected Res post(String token, String path, Object body) throws Exception { return call(token, HttpMethod.POST, path, body); }
    protected Res put(String token, String path, Object body) throws Exception { return call(token, HttpMethod.PUT, path, body); }
    protected Res delete(String token, String path) throws Exception { return call(token, HttpMethod.DELETE, path, null); }

    /** Registers a fresh organization and returns its administrator's access token. */
    protected String newOrg() throws Exception {
        Res r = post(null, "/auth/register", java.util.Map.of("fullName", "Test Admin", "email", UUID.randomUUID() + "@test.example",
                "password", "Password123", "organizationName", "Org " + UUID.randomUUID()));
        if (r.status() != 201) throw new IllegalStateException("register failed: " + r);
        return r.data().path("accessToken").asText();
    }

    protected String memberOf(String adminToken, String role) throws Exception {
        String email = UUID.randomUUID() + "@test.example";
        Res inv = post(adminToken, "/invitations", java.util.Map.of("email", email, "role", role));
        String link = inv.data().path("link").asText();
        Res accepted = post(null, "/auth/accept-invitation", java.util.Map.of("token", link.substring(link.indexOf("token=") + 6), "fullName", role, "password", "Password123"));
        return accepted.data().path("accessToken").asText();
    }

    protected UUID customer(String token) throws Exception {
        return post(token, "/customers", java.util.Map.of("name", "Acme", "status", "ACTIVE")).id();
    }

    protected UUID supplier(String token) throws Exception {
        return post(token, "/suppliers", java.util.Map.of("name", "Parts Co", "status", "ACTIVE")).id();
    }

    protected UUID product(String token, UUID supplierId, int minStock) throws Exception {
        var body = new java.util.HashMap<String, Object>(java.util.Map.of("sku", "SKU-" + UUID.randomUUID(), "name", "Widget", "costPrice", 5, "salePrice", 10, "minStock", minStock));
        body.put("supplierId", supplierId);
        return post(token, "/products", body).id();
    }

    protected UUID warehouse(String token) throws Exception {
        return UUID.fromString(get(token, "/warehouses").data().get(0).path("id").asText());
    }

    protected Res adjust(String token, UUID product, UUID warehouse, int qty) throws Exception {
        return post(token, "/inventory/adjustments", java.util.Map.of("productId", product, "warehouseId", warehouse, "quantity", qty, "note", "test"));
    }

    protected long stock(String token, UUID product) throws Exception {
        return get(token, "/products/" + product).data().path("stock").asLong();
    }
}
