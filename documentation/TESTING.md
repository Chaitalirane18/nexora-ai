# Testing

| Suite | Command | Needs | Covers |
|---|---|---|---|
| Backend (79 tests) | `cd backend && mvn test` | JDK 21, Docker (Testcontainers) | Auth, authorization, tenant isolation, CRUD, inventory incl. concurrent oversell, sales and purchase flows, AI tool authorization, workflow execution, Flyway migrations |
| Analytics service (12 tests) | `cd ai-service && pytest -q` | Python, `requirements-dev.txt` | Forecasting, insufficient-data handling, anomaly detection, internal key |
| Frontend unit (18 tests) | `cd frontend && npm test` | Node | Components, form validation, auth flow, dashboard rendering, assistant streaming |
| End to end (10 tests) | `cd frontend && npm run e2e` | The full stack running on localhost | Registration, login, customers, suppliers, products, purchase orders, sales orders, document upload, AI chat, approval-gated workflow execution, every navigation route |
| Static checks | `npm run typecheck && npm run lint && npm run build` | Node | TypeScript strict, ESLint, production build |

## Running the end-to-end suite

```bash
AUTH_RATE_LIMIT=500 AI_RATE_LIMIT=500 docker compose --profile app up -d --build
cd frontend
npx playwright install chromium      # or: E2E_BROWSER_CHANNEL=msedge to use installed Edge
npm run e2e
```

The suite registers its own organization on every run. The raised rate limits matter: the defaults can throttle a fast test run.

## Not covered by automated tests

Real OpenAI/Anthropic calls, SMTP delivery, and OCR of scanned images.
