// Captures the walkthrough screenshots from a running stack seeded with the demo profile.
//   node e2e/screenshots.mjs   (set E2E_BROWSER_CHANNEL=msedge to use an installed Edge)
import { chromium } from "@playwright/test";
import { fileURLToPath } from "node:url";

const out = fileURLToPath(new URL("../../documentation/screenshots/", import.meta.url));
const browser = await chromium.launch({ channel: process.env.E2E_BROWSER_CHANNEL || undefined });
const page = await browser.newPage({ viewport: { width: 1440, height: 900 } });
const shot = async (name) => {
  await page.waitForLoadState("networkidle");
  await page.waitForTimeout(1500);
  await page.screenshot({ path: `${out}${name}.png` });
  console.log("captured", name);
};
await page.goto("http://localhost:3000/login");
await shot("01-login");
await page.getByLabel("Work email").fill("admin@nexora.demo");
await page.getByLabel("Password").fill(process.env.DEMO_PASSWORD || "Demo@12345");
await page.getByRole("button", { name: "Sign in" }).click();
await page.waitForURL(/dashboard/);
await page.mouse.move(5, 895);
await page.waitForTimeout(2500);
await shot("02-dashboard");
for (const [name, path] of [["03-inventory", "inventory"], ["04-sales-orders", "sales"], ["05-reports", "reports"], ["06-forecasting", "forecasting"], ["07-anomalies", "anomalies"]]) {
  await page.goto(`http://localhost:3000/${path}`);
  await shot(name);
}
await page.goto("http://localhost:3000/assistant");
await page.getByRole("button", { name: "Which suppliers have the highest purchase volume?" }).click();
await page.waitForTimeout(2500);
await page.locator("aside button", { hasText: "Which suppliers" }).first().click().catch(() => {});
await shot("08-ai-assistant");
await page.goto("http://localhost:3000/workflows");
await page.getByText("Low stock replenishment").click();
await shot("09-workflow-builder");
await page.goto("http://localhost:3000/dashboard");
await page.getByRole("button", { name: "Toggle theme" }).click();
await shot("10-dashboard-dark");
await browser.close();
