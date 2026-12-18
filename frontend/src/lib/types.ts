export type Page<T> = { items: T[]; page: number; size: number; totalItems: number; totalPages: number };

export type Me = {
  id: string;
  email: string;
  fullName: string;
  phone: string | null;
  organizationId: string;
  role: string;
  permissions: string[];
  organizations: { id: string; name: string; currency: string; role: string }[];
};

export type Customer = {
  id: string;
  name: string;
  email: string | null;
  phone: string | null;
  company: string | null;
  address: string | null;
  status: "ACTIVE" | "INACTIVE";
};

export type Supplier = {
  id: string;
  name: string;
  email: string | null;
  phone: string | null;
  contactPerson: string | null;
  address: string | null;
  status: "ACTIVE" | "INACTIVE";
};

export type Product = {
  id: string;
  sku: string;
  name: string;
  description: string | null;
  categoryId: string | null;
  category: string | null;
  supplierId: string | null;
  supplier: string | null;
  costPrice: number;
  salePrice: number;
  minStock: number;
  stock: number;
};

export type Named = { id: string; name: string };
export type Warehouse = Named & { location: string | null };
export type Category = Named & { description: string | null };

export type SalesOrder = {
  id: string;
  number: string;
  status: string;
  customerId: string;
  customer: string;
  warehouse: string;
  orderDate: string;
  discount: number;
  taxRate: number;
  subtotal: number;
  taxAmount: number;
  total: number;
  notes: string | null;
  items: { productId: string; product: string; sku: string; quantity: number; unitPrice: number; lineTotal: number }[];
  invoiceId: string | null;
  invoiceNumber: string | null;
};

export type PurchaseOrder = {
  id: string;
  number: string;
  status: string;
  supplier: string;
  warehouse: string;
  orderDate: string;
  expectedDate: string | null;
  taxRate: number;
  subtotal: number;
  taxAmount: number;
  total: number;
  paidAmount: number;
  notes: string | null;
  items: { id: string; product: string; sku: string; quantity: number; receivedQuantity: number; unitCost: number; lineTotal: number }[];
};

export type ToolResult = {
  tool: string;
  title: string;
  columns: string[];
  rows: (string | number | null)[][];
  chart: { type: string; x: number; y: number } | null;
  calculation: string;
  sources: { label: string; href: string }[];
};

export type WfNode = { key: string; type: string; config: Record<string, unknown>; x: number; y: number };
export type WfEdge = { source: string; target: string; branch: string | null };
export type WfDefinition = { name: string; description: string | null; nodes: WfNode[]; edges: WfEdge[] };
export type Workflow = WfDefinition & { id: string; status: string; source: string; updatedAt: string };
export type Execution = {
  id: string;
  workflowId: string;
  workflow: string;
  status: string;
  error: string | null;
  log: { at: string; node: string; type: string; message: string }[];
  createdAt: string;
};
