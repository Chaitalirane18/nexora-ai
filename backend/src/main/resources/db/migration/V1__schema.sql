CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE organizations (
  id uuid PRIMARY KEY,
  name varchar(160) NOT NULL,
  currency varchar(3) NOT NULL DEFAULT 'USD',
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE users (
  id uuid PRIMARY KEY,
  email varchar(255) NOT NULL UNIQUE,
  password_hash varchar(255) NOT NULL,
  full_name varchar(160) NOT NULL,
  phone varchar(40),
  super_admin boolean NOT NULL DEFAULT false,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE roles (
  id smallint PRIMARY KEY,
  name varchar(40) NOT NULL UNIQUE
);
CREATE TABLE permissions (
  code varchar(50) PRIMARY KEY
);
CREATE TABLE role_permissions (
  role_id smallint NOT NULL REFERENCES roles(id),
  permission_code varchar(50) NOT NULL REFERENCES permissions(code),
  PRIMARY KEY (role_id, permission_code)
);

INSERT INTO roles VALUES (1,'SUPER_ADMIN'),(2,'ORGANIZATION_ADMIN'),(3,'MANAGER'),(4,'EMPLOYEE');
INSERT INTO permissions SELECT unnest(ARRAY[
 'DASHBOARD_READ','CUSTOMER_READ','CUSTOMER_WRITE','CUSTOMER_DELETE',
 'SUPPLIER_READ','SUPPLIER_WRITE','SUPPLIER_DELETE','PRODUCT_READ','PRODUCT_WRITE',
 'INVENTORY_READ','INVENTORY_WRITE','SALES_READ','SALES_WRITE',
 'PURCHASE_READ','PURCHASE_WRITE','PURCHASE_APPROVE','PAYMENT_READ','PAYMENT_WRITE',
 'EXPENSE_READ','EXPENSE_WRITE','REPORT_READ','DOCUMENT_READ','DOCUMENT_WRITE',
 'AI_USE','FORECAST_READ','ANOMALY_READ','WORKFLOW_READ','WORKFLOW_WRITE','WORKFLOW_APPROVE',
 'MEMBER_READ','MEMBER_MANAGE','ORG_MANAGE','AUDIT_READ']);
INSERT INTO role_permissions SELECT 1, code FROM permissions;
INSERT INTO role_permissions SELECT 2, code FROM permissions;
INSERT INTO role_permissions SELECT 3, code FROM permissions
  WHERE code NOT IN ('MEMBER_MANAGE','ORG_MANAGE','AUDIT_READ');
INSERT INTO role_permissions SELECT 4, unnest(ARRAY[
 'CUSTOMER_READ','CUSTOMER_WRITE','SUPPLIER_READ','PRODUCT_READ','INVENTORY_READ',
 'SALES_READ','SALES_WRITE','PURCHASE_READ','DOCUMENT_READ','DOCUMENT_WRITE','AI_USE']);

CREATE TABLE departments (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL REFERENCES organizations(id),
  name varchar(120) NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (organization_id, name),
  UNIQUE (organization_id, id)
);

-- A user's membership (and role) within one organization.
CREATE TABLE user_roles (
  id uuid PRIMARY KEY,
  user_id uuid NOT NULL REFERENCES users(id),
  organization_id uuid NOT NULL REFERENCES organizations(id),
  role_id smallint NOT NULL REFERENCES roles(id),
  department_id uuid,
  job_title varchar(120),
  active boolean NOT NULL DEFAULT true,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (user_id, organization_id),
  FOREIGN KEY (organization_id, department_id) REFERENCES departments(organization_id, id)
);
CREATE INDEX ON user_roles (organization_id);

CREATE TABLE invitations (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL REFERENCES organizations(id),
  email varchar(255) NOT NULL,
  role_id smallint NOT NULL REFERENCES roles(id) CHECK (role_id > 1),
  token_hash varchar(64) NOT NULL UNIQUE,
  expires_at timestamptz NOT NULL,
  accepted_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX ON invitations (organization_id);

CREATE TABLE refresh_tokens (
  id uuid PRIMARY KEY,
  user_id uuid NOT NULL REFERENCES users(id),
  organization_id uuid NOT NULL REFERENCES organizations(id),
  family_id uuid NOT NULL,
  token_hash varchar(64) NOT NULL UNIQUE,
  expires_at timestamptz NOT NULL,
  revoked_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX ON refresh_tokens (user_id);
CREATE INDEX ON refresh_tokens (family_id);

CREATE TABLE password_reset_tokens (
  id uuid PRIMARY KEY,
  user_id uuid NOT NULL REFERENCES users(id),
  token_hash varchar(64) NOT NULL UNIQUE,
  expires_at timestamptz NOT NULL,
  used_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE categories (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL REFERENCES organizations(id),
  name varchar(120) NOT NULL,
  description varchar(500),
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (organization_id, name),
  UNIQUE (organization_id, id)
);

CREATE TABLE customers (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL REFERENCES organizations(id),
  name varchar(160) NOT NULL,
  email varchar(255),
  phone varchar(40),
  company varchar(160),
  address varchar(500),
  status varchar(20) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','INACTIVE')),
  deleted_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (organization_id, id)
);
CREATE INDEX ON customers (organization_id, name);

CREATE TABLE suppliers (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL REFERENCES organizations(id),
  name varchar(160) NOT NULL,
  email varchar(255),
  phone varchar(40),
  contact_person varchar(160),
  address varchar(500),
  status varchar(20) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','INACTIVE')),
  deleted_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (organization_id, id)
);
CREATE INDEX ON suppliers (organization_id, name);

CREATE TABLE products (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL REFERENCES organizations(id),
  category_id uuid,
  supplier_id uuid,
  sku varchar(80) NOT NULL,
  name varchar(200) NOT NULL,
  description varchar(1000),
  cost_price numeric(19,2) NOT NULL CHECK (cost_price >= 0),
  sale_price numeric(19,2) NOT NULL CHECK (sale_price >= 0),
  min_stock integer NOT NULL DEFAULT 0 CHECK (min_stock >= 0),
  deleted_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (organization_id, sku),
  UNIQUE (organization_id, id),
  FOREIGN KEY (organization_id, category_id) REFERENCES categories(organization_id, id),
  FOREIGN KEY (organization_id, supplier_id) REFERENCES suppliers(organization_id, id)
);

CREATE TABLE warehouses (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL REFERENCES organizations(id),
  name varchar(120) NOT NULL,
  location varchar(255),
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (organization_id, name),
  UNIQUE (organization_id, id)
);

CREATE TABLE inventory (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL REFERENCES organizations(id),
  product_id uuid NOT NULL,
  warehouse_id uuid NOT NULL,
  quantity integer NOT NULL DEFAULT 0 CHECK (quantity >= 0),
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (organization_id, product_id, warehouse_id),
  FOREIGN KEY (organization_id, product_id) REFERENCES products(organization_id, id),
  FOREIGN KEY (organization_id, warehouse_id) REFERENCES warehouses(organization_id, id)
);

CREATE TABLE stock_movements (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL REFERENCES organizations(id),
  product_id uuid NOT NULL,
  warehouse_id uuid NOT NULL,
  type varchar(30) NOT NULL,
  quantity integer NOT NULL CHECK (quantity <> 0),
  reference varchar(120),
  note varchar(500),
  created_by uuid REFERENCES users(id),
  created_at timestamptz NOT NULL DEFAULT now(),
  FOREIGN KEY (organization_id, product_id) REFERENCES products(organization_id, id),
  FOREIGN KEY (organization_id, warehouse_id) REFERENCES warehouses(organization_id, id)
);
CREATE INDEX ON stock_movements (organization_id, created_at DESC);
CREATE INDEX ON stock_movements (organization_id, product_id);

CREATE TABLE sales_orders (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL REFERENCES organizations(id),
  number varchar(40) NOT NULL,
  customer_id uuid NOT NULL,
  warehouse_id uuid NOT NULL,
  status varchar(20) NOT NULL CHECK (status IN ('DRAFT','CONFIRMED','CANCELLED')),
  order_date date NOT NULL,
  discount numeric(19,2) NOT NULL DEFAULT 0 CHECK (discount >= 0),
  tax_rate numeric(6,3) NOT NULL DEFAULT 0 CHECK (tax_rate >= 0 AND tax_rate <= 100),
  subtotal numeric(19,2) NOT NULL,
  tax_amount numeric(19,2) NOT NULL,
  total numeric(19,2) NOT NULL,
  notes varchar(1000),
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (organization_id, number),
  UNIQUE (organization_id, id),
  FOREIGN KEY (organization_id, customer_id) REFERENCES customers(organization_id, id),
  FOREIGN KEY (organization_id, warehouse_id) REFERENCES warehouses(organization_id, id)
);
CREATE INDEX ON sales_orders (organization_id, order_date);
CREATE INDEX ON sales_orders (organization_id, customer_id);

CREATE TABLE sales_order_items (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL REFERENCES organizations(id),
  sales_order_id uuid NOT NULL,
  product_id uuid NOT NULL,
  quantity integer NOT NULL CHECK (quantity > 0),
  unit_price numeric(19,2) NOT NULL CHECK (unit_price >= 0),
  unit_cost numeric(19,2) NOT NULL CHECK (unit_cost >= 0),
  line_total numeric(19,2) NOT NULL,
  FOREIGN KEY (organization_id, sales_order_id) REFERENCES sales_orders(organization_id, id) ON DELETE CASCADE,
  FOREIGN KEY (organization_id, product_id) REFERENCES products(organization_id, id)
);
CREATE INDEX ON sales_order_items (sales_order_id);

CREATE TABLE invoices (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL REFERENCES organizations(id),
  number varchar(40) NOT NULL,
  sales_order_id uuid NOT NULL UNIQUE,
  customer_id uuid NOT NULL,
  status varchar(20) NOT NULL CHECK (status IN ('UNPAID','PARTIALLY_PAID','PAID','VOID')),
  issue_date date NOT NULL,
  due_date date NOT NULL,
  subtotal numeric(19,2) NOT NULL,
  discount numeric(19,2) NOT NULL,
  tax_amount numeric(19,2) NOT NULL,
  total numeric(19,2) NOT NULL,
  paid_amount numeric(19,2) NOT NULL DEFAULT 0 CHECK (paid_amount >= 0 AND paid_amount <= total),
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (organization_id, number),
  UNIQUE (organization_id, id),
  FOREIGN KEY (organization_id, sales_order_id) REFERENCES sales_orders(organization_id, id),
  FOREIGN KEY (organization_id, customer_id) REFERENCES customers(organization_id, id)
);
CREATE INDEX ON invoices (organization_id, status, due_date);

CREATE TABLE invoice_items (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL REFERENCES organizations(id),
  invoice_id uuid NOT NULL,
  description varchar(250) NOT NULL,
  quantity integer NOT NULL CHECK (quantity > 0),
  unit_price numeric(19,2) NOT NULL,
  line_total numeric(19,2) NOT NULL,
  FOREIGN KEY (organization_id, invoice_id) REFERENCES invoices(organization_id, id) ON DELETE CASCADE
);
CREATE INDEX ON invoice_items (invoice_id);

CREATE TABLE purchase_orders (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL REFERENCES organizations(id),
  number varchar(40) NOT NULL,
  supplier_id uuid NOT NULL,
  warehouse_id uuid NOT NULL,
  status varchar(30) NOT NULL CHECK (status IN ('DRAFT','PENDING_APPROVAL','APPROVED','PARTIALLY_RECEIVED','RECEIVED','CANCELLED')),
  order_date date NOT NULL,
  expected_date date,
  tax_rate numeric(6,3) NOT NULL DEFAULT 0 CHECK (tax_rate >= 0 AND tax_rate <= 100),
  subtotal numeric(19,2) NOT NULL,
  tax_amount numeric(19,2) NOT NULL,
  total numeric(19,2) NOT NULL,
  paid_amount numeric(19,2) NOT NULL DEFAULT 0 CHECK (paid_amount >= 0 AND paid_amount <= total),
  notes varchar(1000),
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (organization_id, number),
  UNIQUE (organization_id, id),
  FOREIGN KEY (organization_id, supplier_id) REFERENCES suppliers(organization_id, id),
  FOREIGN KEY (organization_id, warehouse_id) REFERENCES warehouses(organization_id, id)
);
CREATE INDEX ON purchase_orders (organization_id, order_date);
CREATE INDEX ON purchase_orders (organization_id, supplier_id);

CREATE TABLE purchase_order_items (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL REFERENCES organizations(id),
  purchase_order_id uuid NOT NULL,
  product_id uuid NOT NULL,
  quantity integer NOT NULL CHECK (quantity > 0),
  received_quantity integer NOT NULL DEFAULT 0 CHECK (received_quantity >= 0 AND received_quantity <= quantity),
  unit_cost numeric(19,2) NOT NULL CHECK (unit_cost >= 0),
  line_total numeric(19,2) NOT NULL,
  UNIQUE (organization_id, id),
  FOREIGN KEY (organization_id, purchase_order_id) REFERENCES purchase_orders(organization_id, id) ON DELETE CASCADE,
  FOREIGN KEY (organization_id, product_id) REFERENCES products(organization_id, id)
);
CREATE INDEX ON purchase_order_items (purchase_order_id);

CREATE TABLE goods_receipts (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL REFERENCES organizations(id),
  number varchar(40) NOT NULL,
  purchase_order_id uuid NOT NULL,
  received_date date NOT NULL,
  notes varchar(1000),
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (organization_id, number),
  FOREIGN KEY (organization_id, purchase_order_id) REFERENCES purchase_orders(organization_id, id)
);
CREATE INDEX ON goods_receipts (purchase_order_id);

CREATE TABLE payments (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL REFERENCES organizations(id),
  direction varchar(10) NOT NULL CHECK (direction IN ('INCOMING','OUTGOING')),
  invoice_id uuid,
  purchase_order_id uuid,
  amount numeric(19,2) NOT NULL CHECK (amount > 0),
  method varchar(30) NOT NULL CHECK (method IN ('CASH','BANK_TRANSFER','CARD','CHEQUE','UPI','OTHER')),
  reference varchar(120),
  payment_date date NOT NULL,
  notes varchar(500),
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  CHECK ((direction = 'INCOMING' AND invoice_id IS NOT NULL AND purchase_order_id IS NULL)
      OR (direction = 'OUTGOING' AND purchase_order_id IS NOT NULL AND invoice_id IS NULL)),
  FOREIGN KEY (organization_id, invoice_id) REFERENCES invoices(organization_id, id),
  FOREIGN KEY (organization_id, purchase_order_id) REFERENCES purchase_orders(organization_id, id)
);
CREATE INDEX ON payments (organization_id, payment_date);

CREATE TABLE documents (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL REFERENCES organizations(id),
  filename varchar(255) NOT NULL,
  content_type varchar(120) NOT NULL,
  size_bytes bigint NOT NULL,
  sha256 varchar(64) NOT NULL,
  storage_key varchar(255) NOT NULL,
  status varchar(20) NOT NULL CHECK (status IN ('PROCESSED','FAILED')),
  doc_type varchar(40) NOT NULL,
  extracted_text text,
  summary text,
  extraction jsonb NOT NULL DEFAULT '{}',
  extraction_method varchar(120),
  duplicate_of uuid REFERENCES documents(id) ON DELETE SET NULL,
  uploaded_by uuid REFERENCES users(id),
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (organization_id, id)
);
CREATE INDEX ON documents (organization_id, created_at DESC);
CREATE INDEX ON documents (organization_id, sha256);

CREATE TABLE document_chunks (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL REFERENCES organizations(id),
  document_id uuid NOT NULL,
  chunk_index integer NOT NULL,
  content text NOT NULL,
  embedding vector(1536) NOT NULL,
  embedding_model varchar(120) NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  FOREIGN KEY (organization_id, document_id) REFERENCES documents(organization_id, id) ON DELETE CASCADE
);
CREATE INDEX ON document_chunks (organization_id);
CREATE INDEX ON document_chunks USING hnsw (embedding vector_cosine_ops);

CREATE TABLE expenses (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL REFERENCES organizations(id),
  category varchar(80) NOT NULL,
  description varchar(500) NOT NULL,
  amount numeric(19,2) NOT NULL CHECK (amount > 0),
  expense_date date NOT NULL,
  reference varchar(120),
  document_id uuid,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  FOREIGN KEY (organization_id, document_id) REFERENCES documents(organization_id, id) ON DELETE SET NULL (document_id)
);
CREATE INDEX ON expenses (organization_id, expense_date);

CREATE TABLE ai_conversations (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL REFERENCES organizations(id),
  user_id uuid NOT NULL REFERENCES users(id),
  title varchar(200) NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (organization_id, id)
);
CREATE INDEX ON ai_conversations (organization_id, user_id, updated_at DESC);

CREATE TABLE ai_messages (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL REFERENCES organizations(id),
  conversation_id uuid NOT NULL,
  role varchar(20) NOT NULL CHECK (role IN ('USER','ASSISTANT')),
  content text NOT NULL,
  results jsonb NOT NULL DEFAULT '[]',
  provider varchar(120),
  created_at timestamptz NOT NULL DEFAULT now(),
  FOREIGN KEY (organization_id, conversation_id) REFERENCES ai_conversations(organization_id, id) ON DELETE CASCADE
);
CREATE INDEX ON ai_messages (conversation_id, created_at);

CREATE TABLE anomalies (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL REFERENCES organizations(id),
  type varchar(50) NOT NULL,
  severity varchar(10) NOT NULL CHECK (severity IN ('LOW','MEDIUM','HIGH')),
  score numeric(10,2) NOT NULL,
  reason varchar(1000) NOT NULL,
  recommendation varchar(1000) NOT NULL,
  related jsonb NOT NULL DEFAULT '[]',
  status varchar(20) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN','INVESTIGATING','DISMISSED','RESOLVED')),
  fingerprint varchar(255) NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (organization_id, fingerprint)
);

CREATE TABLE workflows (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL REFERENCES organizations(id),
  name varchar(160) NOT NULL,
  description varchar(1000),
  status varchar(20) NOT NULL CHECK (status IN ('DRAFT','ACTIVE','INACTIVE')),
  source varchar(10) NOT NULL CHECK (source IN ('MANUAL','AI')),
  approved_by uuid REFERENCES users(id),
  approved_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (organization_id, id)
);

CREATE TABLE workflow_nodes (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL REFERENCES organizations(id),
  workflow_id uuid NOT NULL,
  node_key varchar(80) NOT NULL,
  type varchar(30) NOT NULL,
  config jsonb NOT NULL DEFAULT '{}',
  position_x double precision NOT NULL DEFAULT 0,
  position_y double precision NOT NULL DEFAULT 0,
  UNIQUE (workflow_id, node_key),
  FOREIGN KEY (organization_id, workflow_id) REFERENCES workflows(organization_id, id) ON DELETE CASCADE
);

CREATE TABLE workflow_edges (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL REFERENCES organizations(id),
  workflow_id uuid NOT NULL,
  source_key varchar(80) NOT NULL,
  target_key varchar(80) NOT NULL,
  branch varchar(10),
  FOREIGN KEY (organization_id, workflow_id) REFERENCES workflows(organization_id, id) ON DELETE CASCADE,
  FOREIGN KEY (workflow_id, source_key) REFERENCES workflow_nodes(workflow_id, node_key) ON DELETE CASCADE,
  FOREIGN KEY (workflow_id, target_key) REFERENCES workflow_nodes(workflow_id, node_key) ON DELETE CASCADE
);

CREATE TABLE workflow_executions (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL REFERENCES organizations(id),
  workflow_id uuid NOT NULL,
  status varchar(30) NOT NULL CHECK (status IN ('PENDING','RUNNING','WAITING_DELAY','WAITING_APPROVAL','COMPLETED','FAILED','REJECTED')),
  context jsonb NOT NULL DEFAULT '{}',
  log jsonb NOT NULL DEFAULT '[]',
  current_node varchar(80),
  attempts integer NOT NULL DEFAULT 0,
  next_run_at timestamptz NOT NULL DEFAULT now(),
  error varchar(1000),
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  FOREIGN KEY (organization_id, workflow_id) REFERENCES workflows(organization_id, id) ON DELETE CASCADE
);
CREATE INDEX ON workflow_executions (status, next_run_at);
CREATE INDEX ON workflow_executions (organization_id, created_at DESC);

CREATE TABLE notifications (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL REFERENCES organizations(id),
  user_id uuid NOT NULL REFERENCES users(id),
  type varchar(40) NOT NULL,
  title varchar(200) NOT NULL,
  body varchar(1000) NOT NULL,
  link varchar(255),
  read_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX ON notifications (organization_id, user_id, created_at DESC);

CREATE TABLE audit_logs (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL REFERENCES organizations(id),
  user_id uuid REFERENCES users(id),
  action varchar(80) NOT NULL,
  entity_type varchar(60) NOT NULL,
  entity_id uuid,
  details varchar(1000),
  created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX ON audit_logs (organization_id, created_at DESC);

CREATE TABLE document_counters (
  organization_id uuid NOT NULL REFERENCES organizations(id),
  kind varchar(10) NOT NULL,
  value bigint NOT NULL,
  PRIMARY KEY (organization_id, kind)
);
