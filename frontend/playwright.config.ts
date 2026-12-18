import { defineConfig, devices } from "@playwright/test";

/**
 * Runs against an already running stack (frontend :3000, backend :8080, ai-service :8000).
 * Start the backend with AUTH_RATE_LIMIT=500. Set E2E_BROWSER_CHANNEL=msedge to use an installed Edge.
 */
export default defineConfig({
  testDir: "e2e",
  fullyParallel: false,
  workers: 1,
  timeout: 90_000,
  expect: { timeout: 15_000 },
  use: {
    ...devices["Desktop Chrome"],
    viewport: { width: 1440, height: 900 },
    baseURL: process.env.E2E_BASE_URL ?? "http://localhost:3000",
    channel: process.env.E2E_BROWSER_CHANNEL || undefined,
    screenshot: "only-on-failure",
    actionTimeout: 15_000,
  },
});
