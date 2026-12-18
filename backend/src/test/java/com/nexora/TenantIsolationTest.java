package com.nexora;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.common.TenantContext;
import com.nexora.crm.CustomerRepository;
import com.nexora.document.DocumentService;
import com.nexora.document.RagService;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Organization B must never be able to see or touch organization A's records. */
class TenantIsolationTest extends IntegrationTest {
    @Autowired CustomerRepository customers;
    @Autowired DocumentService documents;
    @Autowired RagService rag;

    String a, b;
    UUID customerA, supplierA, productA, warehouseA;

    @BeforeEach
    void setUp() throws Exception {
        a = newOrg();
        b = newOrg();
        customerA = customer(a);
        supplierA = supplier(a);
        productA = product(a, supplierA, 0);
        warehouseA = warehouse(a);
    }

    private TenantContext.Ctx ctx(String token) throws Exception {
        var me = get(token, "/auth/me").data();
        return new TenantContext.Ctx(UUID.fromString(me.path("id").asText()), UUID.fromString(me.path("organizationId").asText()), "TEST", Set.of());
    }

    @Test
    void listsOnlyReturnOwnRows() throws Exception {
        assertThat(get(b, "/customers").data().path("totalItems").asInt()).isZero();
        assertThat(get(b, "/suppliers").data().path("totalItems").asInt()).isZero();
        assertThat(get(b, "/products").data().path("totalItems").asInt()).isZero();
        assertThat(get(b, "/inventory").data().path("totalItems").asInt()).isZero();
    }

    @Test
    void foreignIdsReadAsNotFound() throws Exception {
        assertThat(get(b, "/customers/" + customerA).status()).isEqualTo(404);
        assertThat(get(b, "/suppliers/" + supplierA).status()).isEqualTo(404);
        assertThat(get(b, "/products/" + productA).status()).isEqualTo(404);
    }

    @Test
    void foreignRecordsCannotBeModifiedOrDeleted() throws Exception {
        assertThat(put(b, "/customers/" + customerA, Map.of("name", "pwned", "status", "ACTIVE")).status()).isEqualTo(404);
        assertThat(delete(b, "/customers/" + customerA).status()).isEqualTo(404);
        assertThat(delete(b, "/products/" + productA).status()).isEqualTo(404);
        assertThat(get(a, "/customers/" + customerA).data().path("customer").path("name").asText()).isEqualTo("Acme");
    }

    @Test
    void foreignStockCannotBeAdjusted() throws Exception {
        assertThat(adjust(b, productA, warehouseA, 100).status()).isEqualTo(404);
        assertThat(adjust(b, productA, warehouse(b), 100).status()).isEqualTo(404);
        assertThat(stock(a, productA)).isZero();
    }

    @Test
    void ordersCannotReferenceForeignRecords() throws Exception {
        Object body = Map.of("customerId", customerA, "warehouseId", warehouse(b), "orderDate", LocalDate.now(), "discount", 0, "taxRate", 0,
                "items", List.of(Map.of("productId", productA, "quantity", 1)));
        assertThat(post(b, "/sales-orders", body).status()).isEqualTo(404);
    }

    @Test
    void foreignOrdersInvoicesAndPaymentsAreOutOfReach() throws Exception {
        adjust(a, productA, warehouseA, 10);
        UUID order = post(a, "/sales-orders", Map.of("customerId", customerA, "warehouseId", warehouseA, "orderDate", LocalDate.now(), "discount", 0, "taxRate", 0,
                "items", List.of(Map.of("productId", productA, "quantity", 2)))).id();
        assertThat(get(b, "/sales-orders/" + order).status()).isEqualTo(404);
        assertThat(post(b, "/sales-orders/" + order + "/confirm", null).status()).isEqualTo(404);
        post(a, "/sales-orders/" + order + "/confirm", null);
        String invoice = post(a, "/sales-orders/" + order + "/invoice", Map.of("dueInDays", 30)).data().path("invoiceId").asText();
        assertThat(get(b, "/invoices/" + invoice + "/pdf").status()).isEqualTo(404);
        assertThat(post(b, "/payments", Map.of("invoiceId", invoice, "amount", 5, "method", "CASH", "paymentDate", LocalDate.now())).status()).isEqualTo(404);
    }

    @Test
    void hibernateFiltersFindByIdByTenant() throws Exception {
        assertThat(TenantContext.callAs(ctx(a), () -> customers.findById(customerA))).isPresent();
        assertThat(TenantContext.callAs(ctx(b), () -> customers.findById(customerA))).isEmpty();
    }

    @Test
    void reportsAndDashboardExcludeOtherTenants() throws Exception {
        assertThat(get(b, "/dashboard").data().path("kpis").path("customers").asInt()).isZero();
        assertThat(get(b, "/reports/inventory").data().path("rows")).isEmpty();
    }

    @Test
    void vectorSearchIsScopedToTheOrganization() throws Exception {
        TenantContext.Ctx ctxA = ctx(a), ctxB = ctx(b);
        UUID doc = TenantContext.callAs(ctxA, () -> documents.upload("secret.txt", "confidential acquisition budget for the zephyr project".getBytes(StandardCharsets.UTF_8), "BUSINESS_DOCUMENT"));
        assertThat(TenantContext.callAs(ctxA, () -> rag.search("zephyr acquisition budget", 5))).extracting(RagService.Hit::documentId).contains(doc);
        assertThat(TenantContext.callAs(ctxB, () -> rag.search("zephyr acquisition budget", 5))).isEmpty();
        assertThat(get(b, "/documents/" + doc).status()).isEqualTo(404);
        assertThat(get(b, "/documents/" + doc + "/file").status()).isEqualTo(404);
    }

    @Test
    void theDatabaseItselfRejectsCrossTenantReferences() throws Exception {
        UUID orgB = ctx(b).orgId();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO inventory(id, organization_id, product_id, warehouse_id) VALUES (gen_random_uuid(), ?, ?, ?)", orgB, productA, warehouseA))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }
}
