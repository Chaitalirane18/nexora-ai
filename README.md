# NEXORA AI

Intelligent Enterprise Operations & Decision Platform: a multi-tenant web application for customers, suppliers, inventory, sales, purchasing, payments, reporting, document intelligence, demand forecasting, anomaly detection and approval-gated workflow automation.

![Executive dashboard](documentation/screenshots/02-dashboard.png)

## Features

| Area | What it does |
|---|---|
| Identity | Registration, JWT login with rotating refresh tokens, organizations, invitations, departments, 4 roles, permission checks on the backend |
| Operations | Customers, suppliers, products, categories, warehouses, stock adjustments and transfers, valuation |
| Commerce | Sales orders, invoices with PDF, purchase orders with approval and partial goods receipt, partial payments, expenses |
| Insight | Dashboard with date filters and drill-down, 7 reports, CSV and PDF export |
| AI | Chat over business data through permission-checked tools, document extraction, vector search, demand forecasting, anomaly detection |
| Automation | Visual workflow builder, natural-language copilot, mandatory approval before activation, execution history with retry |
| Platform | Real-time notifications over WebSocket, audit log, rate limiting, light and dark themes |

## Stack

- **Frontend:** Next.js 15, React 19, TypeScript, Tailwind CSS 4, TanStack Query/Table, React Hook Form, Zod, Recharts, React Flow
- **Backend:** Java 21, Spring Boot 3.5, Spring Security, JPA, Flyway, LangChain4j
- **Analytics service:** Python 3.12, FastAPI
- **Data:** PostgreSQL 17 + pgvector, Redis 7

## Quick start (Docker only)

Prerequisite: Docker with Compose v2. Java, Maven, Node and Python are **not** needed for this.

```bash
docker compose --profile app up -d --build
```

The first build takes several minutes. Then open http://localhost:3000. On first start the demo data takes up to a minute to seed.

### Demo accounts

Created only by the `demo` profile (the compose default), never under `prod`. Password for all three: `Demo@12345` (override with `DEMO_PASSWORD`).

| Email | Role |
|---|---|
| `admin@nexora.demo` | Organization admin |
| `manager@nexora.demo` | Manager |
| `employee@nexora.demo` | Employee |

Stop with `docker compose --profile app down` (add `-v` to delete the data).

## Local development

Prerequisites: JDK 21, Maven 3.9, Node 24, Python 3.12+, Docker.

```bash
# 1. PostgreSQL (port 5433) and Redis (port 6380)
docker compose up -d

# 2. Analytics service, port 8000
cd ai-service
python -m venv .venv
.venv/bin/pip install -r requirements.txt     # Windows: .venv\Scripts\pip
.venv/bin/uvicorn app.main:app --port 8000

# 3. Backend, port 8080
cd backend
SPRING_PROFILES_ACTIVE=demo mvn spring-boot:run

# 4. Frontend, port 3000
cd frontend
npm ci
npm run dev
```

## Configuration

All settings come from environment variables; [.env.example](.env.example) lists them. Docker Compose reads a `.env` file next to `docker-compose.yml`. Note that `DB_PASSWORD` only takes effect when the database volume is first created.

## AI configuration

Out of the box `AI_PROVIDER=mock`: a rule-based router answers from live data and the UI labels it as demo mode. To use a real model set:

```bash
AI_PROVIDER=anthropic     # or openai
AI_API_KEY=...            # backend only; never sent to the browser
AI_MODEL=                 # optional, a default is chosen per provider
# optional: real embeddings for document search
EMBEDDING_PROVIDER=openai
EMBEDDING_API_KEY=...
```

## API documentation

Swagger UI: http://localhost:8080/swagger-ui.html (disabled under the `prod` profile). Overview: [documentation/API.md](documentation/API.md).

## More documentation

- [Architecture and ER diagram](documentation/ARCHITECTURE.md)
- [API reference](documentation/API.md)
- [Testing](documentation/TESTING.md)
- [Deployment](documentation/DEPLOYMENT.md)
- [Walkthrough with screenshots](documentation/WALKTHROUGH.md)

## Known limitations

- The OpenAI and Anthropic integrations are implemented but have **not been run against the real APIs** (no key was available during development). All AI testing used the mock provider.
- SMTP delivery has not been tested. In development, password-reset links are written to the backend log; invitation links are shown to the inviting admin.
- Mock embeddings are lexical (hashed words). Semantic document search needs `EMBEDDING_PROVIDER=openai`.
- Image OCR relies on Tesseract (included in the backend image, English only) and has no automated test.
- Payments are records of money received or paid. There is no payment gateway integration.
- Uploaded files are stored on local disk (a Docker volume). WebSocket sessions are held in memory, so running several backend replicas needs shared storage and a message broker.
