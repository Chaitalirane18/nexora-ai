# API

Base path: `/api/v1`. Interactive reference: http://localhost:8080/swagger-ui.html (non-prod profiles).

## Conventions

- Authenticate with `Authorization: Bearer <accessToken>`. Obtain a token from `POST /auth/login`; renew it with `POST /auth/refresh`, which uses the `nexora_refresh` cookie.
- Every JSON response has the shape `{ "success", "data", "error": {"code","message","fields"}, "timestamp" }`.
- Paginated `data` has the shape `{ "items", "page", "size", "totalItems", "totalPages" }`.
- The organization is taken from the token. It is never accepted as a query parameter.

## Endpoints

| Resource | Endpoints | Permission (read / write) |
|---|---|---|
| Auth | `POST /auth/{register,login,refresh,logout,forgot-password,reset-password,accept-invitation,switch-organization,organizations,change-password}`, `GET /auth/me`, `PUT /auth/profile` | public or signed in |
| Organization | `PUT /organization` | `ORG_MANAGE` |
| Team | `/members`, `/departments`, `/invitations` | `MEMBER_READ` / `MEMBER_MANAGE` |
| Audit | `GET /audit-logs` | `AUDIT_READ` |
| Customers | `/customers`, `/customers/{id}`, `/customers/export` | `CUSTOMER_READ` / `CUSTOMER_WRITE`, `CUSTOMER_DELETE` |
| Suppliers | `/suppliers`, `/suppliers/{id}` | `SUPPLIER_READ` / `SUPPLIER_WRITE`, `SUPPLIER_DELETE` |
| Catalog | `/products`, `/categories` | `PRODUCT_READ` / `PRODUCT_WRITE` |
| Inventory | `/warehouses`, `/inventory`, `/inventory/valuation`, `/inventory/movements`, `POST /inventory/{adjustments,transfers}` | `INVENTORY_READ` / `INVENTORY_WRITE` |
| Sales | `/sales-orders`, `POST /sales-orders/{id}/{confirm,cancel,invoice}`, `/invoices`, `/invoices/{id}/pdf` | `SALES_READ` / `SALES_WRITE` |
| Purchasing | `/purchase-orders`, `POST /purchase-orders/{id}/{submit,approve,cancel,receipts}` | `PURCHASE_READ` / `PURCHASE_WRITE`, `PURCHASE_APPROVE` |
| Payments | `/payments` | `PAYMENT_READ` / `PAYMENT_WRITE` |
| Expenses | `/expenses` | `EXPENSE_READ` / `EXPENSE_WRITE` |
| Dashboard | `GET /dashboard?from&to`, `GET /dashboard/export?format=csv\|pdf` | `DASHBOARD_READ` |
| Reports | `GET /reports/{sales,purchases,inventory,payments,customers,suppliers,profitability}?from&to&q&format=json\|csv\|pdf` | `REPORT_READ` |
| Notifications | `/notifications`, `/notifications/unread-count`, `PUT /notifications/{id}?read=`, `POST /notifications/read-all` | signed in, own notifications |
| Workflows | `/workflows`, `POST /workflows/{validate,copilot}`, `POST /workflows/{id}/{activate,deactivate,run}`, `/workflows/executions`, `POST /workflows/executions/{id}/{retry,approve,reject}` | `WORKFLOW_READ` / `WORKFLOW_WRITE`, `WORKFLOW_APPROVE` |
| AI chat | `GET /ai/status`, `/ai/conversations`, `/ai/conversations/{id}/messages` | `AI_USE` |
| Forecast | `GET /forecast/products/{id}?weeks=4` | `FORECAST_READ` |
| Anomalies | `GET /anomalies`, `POST /anomalies/scan`, `PUT /anomalies/{id}` | `ANOMALY_READ` |
| Documents | `/documents`, `/documents/search?q=`, `/documents/{id}`, `/documents/{id}/file`, `POST /documents/{id}/expense` | `DOCUMENT_READ` / `DOCUMENT_WRITE` |

## Streaming chat

`POST /ai/conversations/{id}/messages` with `{"content": "..."}` responds with `text/event-stream`:

- `token`: `{"text"}` part of the answer
- `result`: a structured tool result (columns, rows, chart, calculation, sources)
- `done`: `{"provider"}`
- `error`: `{"message"}`

## WebSocket

Connect to `/ws` and send `{"token": "<accessToken>"}` as the first message. The server answers `{"type":"READY"}` and then pushes `{type, title, body}` notifications.
