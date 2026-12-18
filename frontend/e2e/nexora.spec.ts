import { expect, test, type Page } from "@playwright/test";

test.describe.configure({ mode: "serial" });

const run = Date.now();
const user = { email: `e2e-${run}@example.test`, password: `E2e-${run}!` };
let page: Page;

test.beforeAll(async ({ browser }) => {
  page = await browser.newPage();
});
test.afterAll(async () => {
  await page.close();
});

const dialog = () => page.getByRole("dialog");

test("registration creates an organization and opens the dashboard", async () => {
  await page.goto("/register");
  await page.getByLabel("Your name").fill("E2E Admin");
  await page.getByLabel("Organization name").fill(`E2E Org ${run}`);
  await page.getByLabel("Work email").fill(user.email);
  await page.getByLabel("Password").fill(user.password);
  await page.getByRole("button", { name: "Create account" }).click();
  await expect(page).toHaveURL(/\/dashboard/);
  await expect(page.getByRole("heading", { name: "Executive dashboard" })).toBeVisible();
});

test("login after signing out", async () => {
  await page.getByRole("button", { name: "Account" }).click();
  await page.getByRole("menuitem", { name: "Sign out" }).click();
  await expect(page).toHaveURL(/\/login/);
  await page.goto("/customers");
  await expect(page).toHaveURL(/\/login/);
  await page.getByLabel("Work email").fill(user.email);
  await page.getByLabel("Password").fill(user.password);
  await page.getByRole("button", { name: "Sign in" }).click();
  await expect(page).toHaveURL(/\/dashboard/);
});

test("creating a customer", async () => {
  await page.goto("/customers");
  await page.getByRole("button", { name: "Add customer" }).click();
  await dialog().getByLabel("Name").fill("Acme Fabrication");
  await dialog().getByLabel("Email").fill("buyer@acme.test");
  await dialog().getByRole("button", { name: /save|create|add/i }).click();
  await expect(page.getByRole("link", { name: "Acme Fabrication" })).toBeVisible();
});

test("registering a supplier and adding a product", async () => {
  await page.goto("/suppliers");
  await page.getByRole("button", { name: "Register supplier" }).click();
  await dialog().getByLabel("Company name").fill("Globex Parts");
  await dialog().getByRole("button", { name: /save|create|add/i }).click();
  await expect(page.getByRole("link", { name: "Globex Parts" })).toBeVisible();

  await page.goto("/products");
  await page.getByRole("button", { name: "Add product" }).click();
  await dialog().getByLabel("SKU").fill("E2E-001");
  await dialog().getByLabel("Name").fill("Test bearing");
  await dialog().getByLabel("Cost price").fill("10");
  await dialog().getByLabel("Sale price").fill("25");
  await dialog().getByLabel("Minimum stock level").fill("5");
  await dialog().getByRole("button", { name: /save|create|add/i }).click();
  await expect(page.getByRole("cell", { name: "Test bearing", exact: true })).toBeVisible();
});

test("purchase order: create, submit, approve and receive stock", async () => {
  await page.goto("/inventory");
  await page.getByRole("button", { name: "Warehouses" }).click();
  await dialog().getByRole("button", { name: "Add warehouse" }).click();
  const form = page.getByRole("dialog", { name: "Add warehouse" });
  await form.getByLabel("Name").fill("E2E Warehouse");
  await form.getByLabel("Location").fill("Pune");
  await form.getByRole("button", { name: /save|create|add/i }).click();
  await expect(form).toBeHidden();

  await page.goto("/purchases/new");
  await page.getByLabel("Supplier").selectOption({ label: "Globex Parts" });
  await page.getByLabel("Warehouse").selectOption({ label: "E2E Warehouse" });
  await page.getByLabel("Product").selectOption({ label: "Test bearing (0 in stock)" });
  await page.getByLabel("Qty").fill("40");
  await expect(page.getByTestId("order-total")).toContainText("400");
  await page.getByRole("button", { name: "Save draft" }).click();
  await page.getByRole("button", { name: "Submit for approval" }).click();
  await page.getByRole("button", { name: "Approve" }).click();
  await page.getByRole("button", { name: "Receive goods" }).click();
  await dialog().getByRole("button", { name: "Receive" }).click();
  await expect(page.getByText("Received", { exact: true }).first()).toBeVisible();

  await page.goto("/inventory");
  await expect(page.getByRole("row", { name: /Test bearing/ })).toContainText("40");
});

test("sales order: create, confirm, invoice; stock is deducted", async () => {
  await page.goto("/sales/new");
  await page.getByLabel("Customer").selectOption({ label: "Acme Fabrication" });
  await page.getByLabel("Warehouse").selectOption({ label: "E2E Warehouse" });
  await page.getByLabel("Product").selectOption({ label: "Test bearing (40 in stock)" });
  await page.getByLabel("Qty").fill("6");
  await page.getByRole("button", { name: "Save draft" }).click();
  await page.getByRole("button", { name: "Confirm order" }).click();
  await dialog().getByRole("button", { name: "Confirm" }).click();
  await page.getByRole("button", { name: "Generate invoice" }).click();
  await expect(page.getByRole("button", { name: /\.pdf/ })).toBeVisible();

  await page.goto("/inventory");
  await expect(page.getByRole("row", { name: /Test bearing/ })).toContainText("34");
});

test("uploading a document extracts its text", async () => {
  await page.goto("/documents");
  await page.getByTestId("file-input").setInputFiles({
    name: "invoice-e2e.txt",
    mimeType: "text/plain",
    buffer: Buffer.from("Invoice Number: INV-7781\nDate: 2026-11-30\nSupplier: Globex Parts\nTax: 18.00\nTotal: 118.00\n"),
  });
  await expect(page).toHaveURL(/\/documents\/[0-9a-f-]{36}/);
  await expect(page.getByRole("heading", { name: "invoice-e2e.txt" })).toBeVisible();
  await expect(page.locator("pre")).toContainText("INV-7781");
});

test("asking the AI assistant a question", async () => {
  await page.goto("/assistant");
  await expect(page.getByText(/no language model is configured/).first()).toBeVisible();
  await page.getByLabel("Message").fill("Which products have the lowest stock?");
  await page.getByRole("button", { name: "Send" }).click();
  await expect(page.getByTestId("assistant-message").first()).toBeVisible();
  await expect(page.getByRole("cell", { name: "Test bearing", exact: true })).toBeVisible();
});

test("a workflow cannot run until approved, then executes", async () => {
  const login = await page.request.post("/api/v1/auth/login", { data: { email: user.email, password: user.password } });
  const token = (await login.json()).data.accessToken as string;
  const created = await page.request.post("/api/v1/workflows", {
    headers: { Authorization: `Bearer ${token}` },
    data: {
      name: "E2E manual check",
      description: "Notify managers when run",
      nodes: [
        { key: "start", type: "TRIGGER", config: { event: "MANUAL" }, x: 250, y: 0 },
        { key: "notify", type: "NOTIFICATION", config: { role: "ORGANIZATION_ADMIN", message: "E2E workflow ran" }, x: 250, y: 130 },
        { key: "end", type: "END", config: {}, x: 250, y: 260 },
      ],
      edges: [{ source: "start", target: "notify" }, { source: "notify", target: "end" }],
    },
  });
  expect(created.ok()).toBeTruthy();
  const id = (await created.json()).data.id as string;

  await page.goto(`/workflows/${id}`);
  await expect(page.getByText("This workflow has not run yet.")).toBeVisible();
  await expect(page.getByRole("button", { name: "Run now" })).toBeHidden();
  await page.getByRole("button", { name: "Approve and activate" }).click();
  await dialog().getByRole("button", { name: "Approve and activate" }).click();
  await page.getByRole("button", { name: "Run now" }).click();
  await expect(async () => {
    await page.getByRole("button", { name: "Refresh" }).click();
    await expect(page.getByText(/^completed$/i).first()).toBeVisible({ timeout: 1500 });
  }).toPass({ timeout: 45_000 });
});

test("every navigation route renders without an error state", async () => {
  const routes = ["dashboard", "reports", "customers", "suppliers", "products", "inventory", "sales", "invoices", "purchases",
    "payments", "expenses", "assistant", "forecasting", "anomalies", "documents", "workflows", "notifications", "settings"];
  const failures: string[] = [];
  const onResponse = (r: { status(): number; url(): string }) => {
    if (r.url().includes("/api/v1/") && r.status() >= 500) failures.push(`${r.status()} ${r.url()}`);
  };
  page.on("response", onResponse);
  for (const route of routes) {
    await page.goto(`/${route}`);
    await page.waitForLoadState("networkidle");
    await expect(page.locator("main")).not.toBeEmpty();
    await expect(page.getByText(/something went wrong/i)).toBeHidden();
  }
  page.off("response", onResponse);
  expect(failures).toEqual([]);
});
