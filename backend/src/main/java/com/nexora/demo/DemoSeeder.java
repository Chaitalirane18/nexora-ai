package com.nexora.demo;

import com.nexora.auth.AuthService;
import com.nexora.common.TenantContext;
import com.nexora.document.DocumentService;
import com.nexora.workflow.WorkflowDtos.*;
import com.nexora.workflow.WorkflowService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Development-only sample data: one organization with 18 months of trading history. Runs once. */
@Slf4j
@Component
@Profile("demo & !prod")
@RequiredArgsConstructor
public class DemoSeeder implements ApplicationRunner {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final AuthService auth;
    private final WorkflowService workflows;
    private final DocumentService documents;
    @Value("${nexora.demo.password}")
    private String password;

    private record Prod(UUID id, String name, BigDecimal cost, BigDecimal price, int min) {}

    @Override
    public void run(ApplicationArguments args) {
        if (jdbc.queryForObject("SELECT count(*) FROM users WHERE email = 'admin@nexora.demo'", Long.class) > 0) return;
        log.info("Seeding demo organization...");
        TenantContext.Ctx ctx = tx.execute(s -> seed());
        TenantContext.callAs(ctx, () -> {
            var wf = workflows.save(null, new Definition("Low stock replenishment", "Notify managers and prepare a draft purchase order when a product falls below its minimum level.",
                    List.of(new Node("trigger", "TRIGGER", Map.of("event", "STOCK_CHANGED"), 250, 0),
                            new Node("check", "CONDITION", Map.of("field", "belowMinimum", "operator", "eq", "value", "true"), 250, 130),
                            new Node("notify", "NOTIFICATION", Map.of("role", "MANAGER", "message", "{{productName}} is at {{quantity}} units (minimum {{minStock}})."), 100, 290),
                            new Node("draft", "ACTION", Map.of("action", "CREATE_DRAFT_PURCHASE_ORDER"), 100, 420),
                            new Node("end", "END", Map.of(), 100, 550),
                            new Node("skip", "END", Map.of(), 450, 290)),
                    List.of(new Edge("trigger", "check", null), new Edge("check", "notify", "true"), new Edge("check", "skip", "false"),
                            new Edge("notify", "draft", null), new Edge("draft", "end", null))), "MANUAL");
            workflows.activate(wf.id());
            documents.upload("supplier-agreement.txt", """
                    Supplier framework agreement - Apex Components Ltd

                    Payment terms: invoices are payable within 45 days of the invoice date. A 2% early settlement discount applies to payments made within 10 days.
                    Delivery: standard lead time is 14 calendar days from an approved purchase order. Deliveries later than 21 days attract a 5% service credit.
                    Warranty: all bearings and motors carry an 18 month manufacturer warranty.
                    Renewal: this agreement renews automatically each March unless either party gives 60 days written notice.
                    """.getBytes(StandardCharsets.UTF_8), "BUSINESS_DOCUMENT");
            return null;
        });
        log.info("Demo data ready. Sign in as admin@nexora.demo, manager@nexora.demo or employee@nexora.demo");
    }

    private TenantContext.Ctx seed() {
        Random rnd = new Random(42);
        UUID admin = auth.createUser("admin@nexora.demo", "Alex Morgan", password);
        UUID org = auth.createOrganizationFor(admin, "Northwind Industrial Supply");
        UUID manager = auth.createUser("manager@nexora.demo", "Priya Shah", password);
        UUID employee = auth.createUser("employee@nexora.demo", "Jordan Lee", password);
        UUID ops = id(), sales = id();
        jdbc.update("INSERT INTO departments(id, organization_id, name) VALUES (?,?,'Operations'), (?,?,'Sales')", ops, org, sales, org);
        jdbc.update("INSERT INTO user_roles(id, user_id, organization_id, role_id, department_id, job_title) VALUES (?,?,?,3,?,'Operations Manager'), (?,?,?,4,?,'Sales Associate')",
                id(), manager, org, ops, id(), employee, org, sales);
        UUID main = jdbc.queryForObject("SELECT id FROM warehouses WHERE organization_id = ?", UUID.class, org);
        jdbc.update("INSERT INTO warehouses(id, organization_id, name, location) VALUES (?,?,'East Depot','Newark, NJ')", id(), org);

        String[] categories = {"Bearings", "Electric motors", "Hand tools", "Safety equipment", "Fasteners"};
        List<UUID> categoryIds = new ArrayList<>();
        for (String c : categories) {
            UUID cid = id();
            categoryIds.add(cid);
            jdbc.update("INSERT INTO categories(id, organization_id, name) VALUES (?,?,?)", cid, org, c);
        }
        String[] supplierNames = {"Apex Components Ltd", "Harbor Steelworks", "Meridian Motors", "SafeGuard PPE Co", "Summit Tooling", "Delta Fastening Systems"};
        List<UUID> suppliers = new ArrayList<>();
        for (String n : supplierNames) {
            UUID sid = id();
            suppliers.add(sid);
            jdbc.update("INSERT INTO suppliers(id, organization_id, name, email, contact_person, phone) VALUES (?,?,?,?,?,?)", sid, org, n,
                    "orders@" + n.toLowerCase().replaceAll("[^a-z]", "") + ".example", "Accounts team", "+1 555 01" + (10 + suppliers.size()));
        }
        String[] first = {"Atlas", "Cobalt", "Pioneer", "Granite", "Liberty", "Keystone", "Frontier", "Ridgeline", "Lakeside", "Ironclad", "Beacon", "Evergreen"};
        String[] last = {"Manufacturing", "Logistics", "Construction", "Fabrication"};
        List<UUID> customers = new ArrayList<>();
        for (int i = 0; i < 36; i++) {
            UUID cid = id();
            customers.add(cid);
            String company = first[i % 12] + " " + last[(i / 12 + i) % 4];
            jdbc.update("INSERT INTO customers(id, organization_id, name, company, email, phone, address) VALUES (?,?,?,?,?,?,?)", cid, org, company, company + " Inc.",
                    "purchasing@" + company.toLowerCase().replace(" ", "") + ".example", "+1 555 02" + (10 + i), (100 + i * 7) + " Commerce Way");
        }
        String[][] names = {{"Deep groove bearing 6204", "Tapered roller bearing 30205", "Pillow block UCP206", "Needle bearing HK1612", "Thrust bearing 51104", "Spherical bearing 22208"},
                {"Induction motor 0.75 kW", "Induction motor 2.2 kW", "Gear motor 1.5 kW", "Servo motor 400 W", "Brake motor 3 kW", "Fan motor 250 W"},
                {"Torque wrench 1/2in", "Combination spanner set", "Digital caliper 150mm", "Impact driver kit", "Hex key set", "Pipe wrench 14in"},
                {"Safety helmet", "Nitrile gloves (box)", "Hi-vis vest", "Safety glasses", "Ear defenders", "Steel toe boots"},
                {"Hex bolt M8 (100)", "Hex nut M8 (200)", "Flat washer M10 (500)", "Anchor bolt M12 (50)", "Self-tapping screws (250)", "Threaded rod M16"}};
        double[][] cost = {{6, 14, 22, 4, 9, 38}, {120, 260, 310, 190, 420, 75}, {48, 36, 29, 140, 12, 21}, {11, 7, 5, 4, 14, 52}, {9, 6, 13, 31, 8, 7}};
        List<Prod> products = new ArrayList<>();
        for (int c = 0; c < 5; c++) for (int i = 0; i < 6; i++) {
            BigDecimal cp = BigDecimal.valueOf(cost[c][i]).setScale(2);
            Prod p = new Prod(id(), names[c][i], cp, cp.multiply(BigDecimal.valueOf(1.45 + rnd.nextInt(35) / 100.0)).setScale(2, RoundingMode.HALF_UP), 20 + rnd.nextInt(5) * 10);
            products.add(p);
            jdbc.update("INSERT INTO products(id, organization_id, category_id, supplier_id, sku, name, cost_price, sale_price, min_stock) VALUES (?,?,?,?,?,?,?,?,?)",
                    p.id, org, categoryIds.get(c), suppliers.get((c + (i > 3 ? 1 : 0)) % suppliers.size()), "NW-%d%02d".formatted(c + 1, i + 1), p.name, p.cost, p.price, p.min);
        }

        LocalDate today = LocalDate.now();
        int so = 0, inv = 0, po = 0;
        List<Object[]> orderRows = new ArrayList<>(), itemRows = new ArrayList<>(), invoiceRows = new ArrayList<>(), invoiceItems = new ArrayList<>(), payments = new ArrayList<>();
        for (LocalDate day = today.minusMonths(18); !day.isAfter(today); day = day.plusDays(1)) {
            double season = 1 + 0.3 * Math.sin(2 * Math.PI * (day.getDayOfYear() - 80) / 365.0);
            int count = day.getDayOfWeek().getValue() > 5 ? rnd.nextInt(2) : (int) Math.round((1.5 + rnd.nextInt(3)) * season);
            for (int k = 0; k < count; k++) {
                UUID orderId = id(), customer = customers.get(rnd.nextInt(customers.size())), invoiceId = id();
                BigDecimal subtotal = BigDecimal.ZERO;
                Set<Integer> picked = new HashSet<>();
                int lines = 1 + rnd.nextInt(3);
                while (picked.size() < lines) picked.add(rnd.nextInt(products.size()));
                for (int idx : picked) {
                    Prod p = products.get(idx);
                    int qty = 2 + rnd.nextInt(p.cost.doubleValue() > 100 ? 5 : 30);
                    BigDecimal line = p.price.multiply(BigDecimal.valueOf(qty));
                    subtotal = subtotal.add(line);
                    itemRows.add(new Object[]{id(), org, orderId, p.id, qty, p.price, p.cost, line});
                    invoiceItems.add(new Object[]{id(), org, invoiceId, p.name, qty, p.price, line});
                }
                BigDecimal tax = subtotal.multiply(new BigDecimal("0.08")).setScale(2, RoundingMode.HALF_UP), total = subtotal.add(tax);
                String number = "SO-%05d".formatted(++so);
                orderRows.add(new Object[]{orderId, org, number, customer, main, day, subtotal, tax, total, at(day), at(day)});
                long age = day.until(today, java.time.temporal.ChronoUnit.DAYS);
                BigDecimal paid = BigDecimal.ZERO;
                String status = "UNPAID";
                int roll = rnd.nextInt(100);
                if (age > 75 ? roll < 96 : age > 20 && roll < 55) { paid = total; status = "PAID"; }
                else if (age > 10 && roll < 75) { paid = total.divide(BigDecimal.valueOf(2), 2, RoundingMode.DOWN); status = "PARTIALLY_PAID"; }
                invoiceRows.add(new Object[]{invoiceId, org, "INV-%05d".formatted(++inv), orderId, customer, status, day, day.plusDays(30), subtotal, tax, total, paid});
                if (paid.signum() > 0) payments.add(new Object[]{id(), org, "INCOMING", invoiceId, null, paid, new String[]{"BANK_TRANSFER", "CARD", "CHEQUE"}[rnd.nextInt(3)], day.plusDays(Math.min(age, 5 + rnd.nextInt(15)))});
            }
        }
        jdbc.batchUpdate("INSERT INTO sales_orders(id, organization_id, number, customer_id, warehouse_id, status, order_date, tax_rate, subtotal, tax_amount, total, created_at, updated_at) VALUES (?,?,?,?,?,'CONFIRMED',?,8,?,?,?,?,?)", orderRows);
        jdbc.batchUpdate("INSERT INTO sales_order_items(id, organization_id, sales_order_id, product_id, quantity, unit_price, unit_cost, line_total) VALUES (?,?,?,?,?,?,?,?)", itemRows);
        jdbc.batchUpdate("INSERT INTO invoices(id, organization_id, number, sales_order_id, customer_id, status, issue_date, due_date, subtotal, discount, tax_amount, total, paid_amount) VALUES (?,?,?,?,?,?,?,?,?,0,?,?,?)", invoiceRows);
        jdbc.batchUpdate("INSERT INTO invoice_items(id, organization_id, invoice_id, description, quantity, unit_price, line_total) VALUES (?,?,?,?,?,?,?)", invoiceItems);

        for (LocalDate day = today.minusMonths(18); !day.isAfter(today.minusDays(3)); day = day.plusDays(6)) {
            Prod p = products.get(rnd.nextInt(products.size()));
            UUID orderId = id();
            int qty = 100 + rnd.nextInt(200);
            BigDecimal subtotal = p.cost.multiply(BigDecimal.valueOf(qty));
            long age = day.until(today, java.time.temporal.ChronoUnit.DAYS);
            String status = age > 35 ? "RECEIVED" : age > 20 ? "APPROVED" : age > 9 ? "PENDING_APPROVAL" : "DRAFT";
            BigDecimal paid = age > 60 ? subtotal : BigDecimal.ZERO;
            jdbc.update("INSERT INTO purchase_orders(id, organization_id, number, supplier_id, warehouse_id, status, order_date, expected_date, subtotal, tax_amount, total, paid_amount) VALUES (?,?,?,(SELECT supplier_id FROM products WHERE id = ?),?,?,?,?,?,0,?,?)",
                    orderId, org, "PO-%05d".formatted(++po), p.id, main, status, day, day.plusDays(14), subtotal, subtotal, paid);
            jdbc.update("INSERT INTO purchase_order_items(id, organization_id, purchase_order_id, product_id, quantity, received_quantity, unit_cost, line_total) VALUES (?,?,?,?,?,?,?,?)",
                    id(), org, orderId, p.id, qty, "RECEIVED".equals(status) ? qty : 0, p.cost, subtotal);
            if ("RECEIVED".equals(status)) jdbc.update("INSERT INTO goods_receipts(id, organization_id, number, purchase_order_id, received_date) VALUES (?,?,?,?,?)", id(), org, "GRN-%05d".formatted(po), orderId, day.plusDays(9 + rnd.nextInt(9)));
            if (paid.signum() > 0) payments.add(new Object[]{id(), org, "OUTGOING", null, orderId, paid, "BANK_TRANSFER", day.plusDays(40)});
        }
        jdbc.batchUpdate("INSERT INTO payments(id, organization_id, direction, invoice_id, purchase_order_id, amount, method, payment_date) VALUES (?,?,?,?,?,?,?,?)", payments);

        for (int i = 0; i < products.size(); i++) {
            Prod p = products.get(i);
            int qty = i % 6 == 2 ? p.min / 3 : p.min + 40 + rnd.nextInt(250);
            jdbc.update("INSERT INTO inventory(id, organization_id, product_id, warehouse_id, quantity) VALUES (?,?,?,?,?)", id(), org, p.id, main, qty);
            jdbc.update("INSERT INTO stock_movements(id, organization_id, product_id, warehouse_id, type, quantity, note, created_by) VALUES (?,?,?,?,'OPENING_BALANCE',?,'Demo opening balance',?)", id(), org, p.id, main, qty, admin);
        }
        for (int i = 0; i < 14; i++) {
            int q = i == 13 ? 640 : 4 + rnd.nextInt(9);
            jdbc.update("INSERT INTO stock_movements(id, organization_id, product_id, warehouse_id, type, quantity, note, created_by, created_at) VALUES (?,?,?,?,'ADJUSTMENT',?,'Cycle count',?,?)",
                    id(), org, products.get(i).id, main, q, manager, at(today.minusDays(200 - i * 14)));
        }

        for (int m = 17; m >= 0; m--) {
            LocalDate date = today.minusMonths(m).withDayOfMonth(1);
            expense(org, "Payroll", "Monthly payroll", 21500 + rnd.nextInt(2200), date, null);
            expense(org, "Rent", "Warehouse and office rent", 6200, date, null);
            expense(org, "Utilities", "Power, water and connectivity", 1500 + rnd.nextInt(500), date, null);
            if (m == 2) expense(org, "Maintenance", "Emergency forklift fleet repair", 38500, date, "SVC-7781");
        }
        expense(org, "Utilities", "Courier account top-up", 940, today.minusDays(9), "FRT-2291");
        expense(org, "Utilities", "Courier account top-up", 940, today.minusDays(6), "FRT-2291");

        for (Object[] c : new Object[][]{{"SO", so}, {"INV", inv}, {"PO", po}, {"GRN", po}})
            jdbc.update("INSERT INTO document_counters(organization_id, kind, value) VALUES (?,?,?)", org, c[0], c[1]);
        Set<String> perms = new HashSet<>(jdbc.queryForList("SELECT code FROM permissions", String.class));
        return new TenantContext.Ctx(admin, org, "ORGANIZATION_ADMIN", perms);
    }

    private void expense(UUID org, String category, String description, int amount, LocalDate date, String reference) {
        jdbc.update("INSERT INTO expenses(id, organization_id, category, description, amount, expense_date, reference) VALUES (?,?,?,?,?,?,?)", id(), org, category, description, BigDecimal.valueOf(amount), date, reference);
    }

    private static UUID id() { return UUID.randomUUID(); }
    private static Timestamp at(LocalDate d) { return Timestamp.from(d.atTime(10, 0).toInstant(ZoneOffset.UTC)); }
}
