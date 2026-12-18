package com.nexora;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** CRUD, inventory arithmetic, sales, purchases and payments. */
class CommerceTest extends IntegrationTest {
    String t;
    UUID customer, supplier, product, warehouse;

    @BeforeEach
    void setUp() throws Exception {
        t = newOrg();
        customer = customer(t);
        supplier = supplier(t);
        product = product(t, supplier, 5);
        warehouse = warehouse(t);
    }

    private UUID salesOrder(int qty, int discount, int taxRate) throws Exception {
        return post(t, "/sales-orders", Map.of("customerId", customer, "warehouseId", warehouse, "orderDate", LocalDate.now(), "discount", discount, "taxRate", taxRate,
                "items", List.of(Map.of("productId", product, "quantity", qty)))).id();
    }

    private String invoiced(int qty) throws Exception {
        adjust(t, product, warehouse, qty);
        UUID id = salesOrder(qty, 0, 0);
        post(t, "/sales-orders/" + id + "/confirm", null);
        return post(t, "/sales-orders/" + id + "/invoice", Map.of("dueInDays", 30)).data().path("invoiceId").asText();
    }

    private int pay(Object invoiceId, int amount) throws Exception {
        return post(t, "/payments", Map.of("invoiceId", invoiceId, "amount", amount, "method", "BANK_TRANSFER", "paymentDate", LocalDate.now())).status();
    }

    @Test
    void customerCrudWithSoftDelete() throws Exception {
        assertThat(put(t, "/customers/" + customer, Map.of("name", "Renamed", "status", "INACTIVE")).data().path("name").asText()).isEqualTo("Renamed");
        assertThat(get(t, "/customers?q=renam").data().path("totalItems").asInt()).isEqualTo(1);
        assertThat(delete(t, "/customers/" + customer).status()).isEqualTo(200);
        assertThat(get(t, "/customers/" + customer).status()).isEqualTo(404);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM customers WHERE id = ? AND deleted_at IS NOT NULL", Long.class, customer)).isEqualTo(1);
    }

    @Test
    void supplierCrud() throws Exception {
        assertThat(put(t, "/suppliers/" + supplier, Map.of("name", "New name", "status", "ACTIVE")).status()).isEqualTo(200);
        assertThat(get(t, "/suppliers/" + supplier).data().path("supplier").path("name").asText()).isEqualTo("New name");
    }

    @Test
    void duplicateSkuIsAConflict() throws Exception {
        Object body = Map.of("sku", "SAME", "name", "One", "costPrice", 1, "salePrice", 2, "minStock", 0);
        assertThat(post(t, "/products", body).status()).isEqualTo(201);
        assertThat(post(t, "/products", body).status()).isEqualTo(409);
    }

    @Test
    void stockCannotGoNegative() throws Exception {
        adjust(t, product, warehouse, 3);
        assertThat(adjust(t, product, warehouse, -4).status()).isEqualTo(409);
        assertThat(stock(t, product)).isEqualTo(3);
    }

    @Test
    void failedTransferLeavesBothWarehousesUntouched() throws Exception {
        UUID east = post(t, "/warehouses", Map.of("name", "East")).id();
        adjust(t, product, warehouse, 5);
        assertThat(post(t, "/inventory/transfers", Map.of("productId", product, "fromWarehouseId", warehouse, "toWarehouseId", east, "quantity", 9)).status()).isEqualTo(409);
        assertThat(stock(t, product)).isEqualTo(5);
        assertThat(post(t, "/inventory/transfers", Map.of("productId", product, "fromWarehouseId", warehouse, "toWarehouseId", east, "quantity", 2)).status()).isEqualTo(200);
        assertThat(stock(t, product)).isEqualTo(5);
    }

    @Test
    void valuationUsesCostPrice() throws Exception {
        adjust(t, product, warehouse, 7);
        assertThat(get(t, "/inventory/valuation").data().path("costValue").asDouble()).isEqualTo(35);
    }

    @Test
    void orderTotalsApplyDiscountBeforeTax() throws Exception {
        var order = get(t, "/sales-orders/" + salesOrder(10, 20, 10)).data();
        assertThat(order.path("subtotal").asDouble()).isEqualTo(100);
        assertThat(order.path("taxAmount").asDouble()).isEqualTo(8);
        assertThat(order.path("total").asDouble()).isEqualTo(88);
    }

    @Test
    void confirmingDeductsStockOnce() throws Exception {
        adjust(t, product, warehouse, 20);
        UUID id = salesOrder(6, 0, 0);
        assertThat(post(t, "/sales-orders/" + id + "/confirm", null).status()).isEqualTo(200);
        assertThat(post(t, "/sales-orders/" + id + "/confirm", null).status()).isEqualTo(409);
        assertThat(stock(t, product)).isEqualTo(14);
    }

    @Test
    void confirmingWithoutStockRollsBack() throws Exception {
        adjust(t, product, warehouse, 2);
        UUID id = salesOrder(6, 0, 0);
        assertThat(post(t, "/sales-orders/" + id + "/confirm", null).status()).isEqualTo(409);
        assertThat(get(t, "/sales-orders/" + id).data().path("status").asText()).isEqualTo("DRAFT");
        assertThat(stock(t, product)).isEqualTo(2);
    }

    @Test
    void concurrentConfirmationsCannotOversell() throws Exception {
        adjust(t, product, warehouse, 10);
        List<Callable<Integer>> jobs = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            UUID id = salesOrder(3, 0, 0);
            jobs.add(() -> post(t, "/sales-orders/" + id + "/confirm", null).status());
        }
        int succeeded = 0;
        try (var pool = Executors.newFixedThreadPool(8)) {
            for (var f : pool.invokeAll(jobs)) if (f.get() == 200) succeeded++;
        }
        assertThat(succeeded).isEqualTo(3);
        assertThat(stock(t, product)).isEqualTo(1);
    }

    @Test
    void cancellingAConfirmedOrderRestoresStock() throws Exception {
        adjust(t, product, warehouse, 10);
        UUID id = salesOrder(4, 0, 0);
        post(t, "/sales-orders/" + id + "/confirm", null);
        assertThat(post(t, "/sales-orders/" + id + "/cancel", null).status()).isEqualTo(200);
        assertThat(stock(t, product)).isEqualTo(10);
    }

    @Test
    void partialThenFullPaymentUpdatesInvoiceStatus() throws Exception {
        String invoice = invoiced(10);
        assertThat(pay(invoice, 40)).isEqualTo(201);
        assertThat(get(t, "/invoices").data().path("items").get(0).path("status").asText()).isEqualTo("PARTIALLY_PAID");
        assertThat(pay(invoice, 60)).isEqualTo(201);
        assertThat(get(t, "/invoices").data().path("items").get(0).path("status").asText()).isEqualTo("PAID");
    }

    @Test
    void overpaymentIsRejected() throws Exception {
        assertThat(pay(invoiced(10), 101)).isEqualTo(409);
    }

    @Test
    void cardNumbersAreRefusedInPaymentReferences() throws Exception {
        assertThat(post(t, "/payments", Map.of("invoiceId", invoiced(10), "amount", 5, "method", "CARD", "reference", "4111 1111 1111 1111", "paymentDate", LocalDate.now())).status()).isEqualTo(400);
    }

    @Test
    void invoicePdfIsGenerated() throws Exception {
        String invoice = invoiced(3);
        var res = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/invoices/" + invoice + "/pdf").header("Authorization", "Bearer " + t)).andReturn().getResponse();
        assertThat(res.getStatus()).isEqualTo(200);
        assertThat(new String(res.getContentAsByteArray(), 0, 4)).isEqualTo("%PDF");
    }

    @Test
    void purchaseOrderLifecycle() throws Exception {
        var created = post(t, "/purchase-orders", Map.of("supplierId", supplier, "warehouseId", warehouse, "orderDate", LocalDate.now(), "taxRate", 0,
                "items", List.of(Map.of("productId", product, "quantity", 10))));
        String path = "/purchase-orders/" + created.id();
        String item = created.data().path("items").get(0).path("id").asText();
        Object six = Map.of("receivedDate", LocalDate.now(), "items", List.of(Map.of("itemId", item, "quantity", 6)));

        assertThat(post(t, path + "/receipts", six).status()).as("cannot receive a draft").isEqualTo(409);
        assertThat(post(t, path + "/submit", null).status()).isEqualTo(200);
        assertThat(post(t, path + "/approve", null).status()).isEqualTo(200);
        assertThat(post(t, path + "/receipts", six).data().path("status").asText()).isEqualTo("PARTIALLY_RECEIVED");
        assertThat(stock(t, product)).isEqualTo(6);
        assertThat(post(t, path + "/receipts", six).status()).as("cannot over-receive").isEqualTo(409);
        assertThat(stock(t, product)).isEqualTo(6);
        assertThat(post(t, path + "/receipts", Map.of("receivedDate", LocalDate.now(), "items", List.of(Map.of("itemId", item, "quantity", 4)))).data().path("status").asText()).isEqualTo("RECEIVED");
        assertThat(post(t, "/payments", Map.of("purchaseOrderId", created.id(), "amount", 50, "method", "CASH", "paymentDate", LocalDate.now())).status()).isEqualTo(201);
    }

    @Test
    void employeesCannotApprovePurchaseOrders() throws Exception {
        UUID id = post(t, "/purchase-orders", Map.of("supplierId", supplier, "warehouseId", warehouse, "orderDate", LocalDate.now(), "taxRate", 0,
                "items", List.of(Map.of("productId", product, "quantity", 1)))).id();
        assertThat(post(memberOf(t, "EMPLOYEE"), "/purchase-orders/" + id + "/approve", null).status()).isEqualTo(403);
    }

    @Test
    void dashboardIsComputedFromRecords() throws Exception {
        invoiced(10);
        var kpis = get(t, "/dashboard").data().path("kpis");
        assertThat(kpis.path("revenue").asDouble()).isEqualTo(100);
        assertThat(kpis.path("cogs").asDouble()).isEqualTo(50);
        assertThat(kpis.path("outstandingInvoices").asDouble()).isEqualTo(100);
    }

    @Test
    void everyReportRuns() throws Exception {
        invoiced(2);
        for (String type : List.of("sales", "purchases", "inventory", "payments", "customers", "suppliers", "profitability")) {
            assertThat(get(t, "/reports/" + type).status()).as(type).isEqualTo(200);
        }
    }
}
