# Architecture

```mermaid
flowchart LR
  B[Browser] -->|HTTP, SSE| F[Next.js :3000]
  F -->|/api rewrite| S[Spring Boot :8080]
  B -->|WebSocket /ws| S
  S --> P[(PostgreSQL + pgvector)]
  S --> R[(Redis: rate limits)]
  S -->|internal key| A[FastAPI :8000<br/>forecasting, anomalies]
  S -.->|optional| L[OpenAI / Anthropic]
```

## Backend modules (`backend/src/main/java/com/nexora`)

| Package | Responsibility |
|---|---|
| `security`, `auth`, `org` | JWT, permission resolution, rate limiting, users, organizations, members, invitations |
| `crm`, `catalog`, `inventory` | Customers, suppliers, products, categories, warehouses, stock |
| `sales`, `purchase`, `finance` | Orders, invoices, goods receipts, payments, expenses |
| `analytics` | Dashboard, reports, exports |
| `ai`, `document` | Tools, providers, chat, forecasting and anomaly orchestration, extraction, RAG |
| `workflow`, `events`, `notification` | Workflow engine, domain events, WebSocket notifications |
| `common` | Tenant context, error handling, audit, numbering, exporters |

## Tenant isolation

1. The access token identifies the user and active organization. Membership, role and permissions are re-read from the database on every request.
2. JPA entities carry Hibernate's `@TenantId`; the current organization is applied to every entity query.
3. Hand-written SQL filters on `organization_id` explicitly.
4. The schema uses composite foreign keys `(organization_id, id)`, so the database itself rejects, for example, an order in organization A that references a customer in organization B.

## Sessions

Access tokens last 15 minutes and live in browser memory. The refresh token is an `HttpOnly`, `SameSite=Strict` cookie, rotated on every use; reusing an old one revokes its whole token family.

## AI safety boundaries

- The model cannot run SQL. It can call a fixed set of read-only tools in `ai/BusinessTools`, each of which checks the caller's permissions and runs inside the caller's organization.
- The workflow copilot only produces a definition. It is saved as a draft and cannot run until a user with `WORKFLOW_APPROVE` activates it.
- Values extracted from documents become an expense only after a user reviews and submits them.

## Workflow engine

Executions are rows in PostgreSQL, claimed with `FOR UPDATE SKIP LOCKED`. Each node runs in its own transaction and is attempted up to 3 times with backoff. Approval and delay nodes park the execution until a decision or a due time.

## Entity relationships

Every business table also has `organization_id -> organizations.id`; those edges are omitted for readability.

```mermaid
erDiagram
  organizations ||--o{ user_roles : has
  users ||--o{ user_roles : "member through"
  roles ||--o{ user_roles : grants
  roles ||--o{ role_permissions : has
  permissions ||--o{ role_permissions : in
  departments ||--o{ user_roles : groups
  roles ||--o{ invitations : offers
  users ||--o{ refresh_tokens : owns
  users ||--o{ password_reset_tokens : owns

  categories ||--o{ products : classifies
  suppliers ||--o{ products : supplies
  products ||--o{ inventory : "stocked as"
  warehouses ||--o{ inventory : holds
  products ||--o{ stock_movements : moves
  warehouses ||--o{ stock_movements : records

  customers ||--o{ sales_orders : places
  warehouses ||--o{ sales_orders : fulfils
  sales_orders ||--o{ sales_order_items : contains
  products ||--o{ sales_order_items : "sold as"
  sales_orders ||--o{ invoices : bills
  customers ||--o{ invoices : owes
  invoices ||--o{ invoice_items : contains

  suppliers ||--o{ purchase_orders : receives
  warehouses ||--o{ purchase_orders : "delivered to"
  purchase_orders ||--o{ purchase_order_items : contains
  products ||--o{ purchase_order_items : "ordered as"
  purchase_orders ||--o{ goods_receipts : "received by"
  invoices |o--o{ payments : "settled by"
  purchase_orders |o--o{ payments : "settled by"

  documents ||--o{ document_chunks : "split into"
  documents |o--o{ expenses : evidences
  users ||--o{ documents : uploads

  users ||--o{ ai_conversations : owns
  ai_conversations ||--o{ ai_messages : contains

  workflows ||--o{ workflow_nodes : contains
  workflows ||--o{ workflow_edges : contains
  workflows ||--o{ workflow_executions : "runs as"

  users ||--o{ notifications : receives
  users |o--o{ audit_logs : performs
```

`anomalies` and `document_counters` are scoped by organization only. The authoritative schema is [V1__schema.sql](../backend/src/main/resources/db/migration/V1__schema.sql).
