import { z } from "zod";

const optional = (max: number) => z.string().max(max).transform((v) => (v.trim() === "" ? null : v.trim())).nullable();
const email = z.union([z.literal(""), z.string().email("Enter a valid email address"), z.null()]).transform((v) => v || null);
const required = (name: string, max = 200) => z.string().trim().min(1, `${name} is required`).max(max);
const amount = z.coerce.number({ invalid_type_error: "Enter a number" }).min(0, "Cannot be negative");
const positive = z.coerce.number({ invalid_type_error: "Enter a number" }).positive("Must be greater than 0");
const whole = z.coerce.number().int("Enter a whole number");

export const customerSchema = z.object({
  name: required("Name", 160), email, phone: optional(40), company: optional(160), address: optional(500),
  status: z.enum(["ACTIVE", "INACTIVE"]),
});

export const supplierSchema = z.object({
  name: required("Name", 160), email, phone: optional(40), contactPerson: optional(160), address: optional(500),
  status: z.enum(["ACTIVE", "INACTIVE"]),
});

export const productSchema = z.object({
  sku: required("SKU", 80), name: required("Name"), description: optional(1000),
  categoryId: optional(50), supplierId: optional(50),
  costPrice: amount, salePrice: amount, minStock: whole.min(0, "Cannot be negative"),
});

export const namedSchema = z.object({ name: required("Name", 120) });
export const categorySchema = z.object({ name: required("Name", 120), description: optional(500) });
export const warehouseSchema = z.object({ name: required("Name", 120), location: optional(255) });

export const adjustmentSchema = z.object({
  productId: required("Product"), warehouseId: required("Warehouse"),
  quantity: whole.refine((v) => v !== 0, "Enter a non-zero quantity"), note: required("Reason", 500),
});

export const transferSchema = z.object({
  productId: required("Product"), fromWarehouseId: required("Source"), toWarehouseId: required("Destination"),
  quantity: whole.positive("Must be greater than 0"), note: optional(500),
}).refine((v) => v.fromWarehouseId !== v.toWarehouseId, { path: ["toWarehouseId"], message: "Choose a different warehouse" });

export const paymentSchema = z.object({
  amount: positive, method: z.enum(["BANK_TRANSFER", "CASH", "CARD", "CHEQUE", "UPI", "OTHER"]),
  reference: optional(120), paymentDate: required("Date"), notes: optional(500),
});

export const expenseSchema = z.object({
  category: required("Category", 80), description: required("Description", 500), amount: positive,
  expenseDate: required("Date"), reference: optional(120),
});

export const inviteSchema = z.object({
  email: z.string().email("Enter a valid email address"), role: z.enum(["ORGANIZATION_ADMIN", "MANAGER", "EMPLOYEE"]),
});

export const memberSchema = z.object({
  role: z.enum(["ORGANIZATION_ADMIN", "MANAGER", "EMPLOYEE"]),
  departmentId: optional(50), jobTitle: optional(120),
  active: z.enum(["true", "false"]).transform((v) => v === "true"),
});

export const organizationSchema = z.object({
  name: required("Name", 160), currency: z.string().regex(/^[A-Z]{3}$/, "Use a 3-letter code, e.g. USD"),
});

export const profileSchema = z.object({ fullName: required("Name", 160), phone: optional(40) });

export const passwordSchema = z.object({
  currentPassword: required("Current password", 72),
  newPassword: z.string().min(8, "Password must be at least 8 characters").max(72),
});

export const loginSchema = z.object({
  email: z.string().email("Enter a valid email address"),
  password: z.string().min(1, "Password is required"),
});

export const registerSchema = z.object({
  fullName: required("Your name", 160),
  organizationName: required("Organization name", 160),
  email: z.string().email("Enter a valid email address"),
  password: z.string().min(8, "Password must be at least 8 characters").max(72),
});

export const paymentMethods = [
  { value: "BANK_TRANSFER", label: "Bank transfer" }, { value: "CASH", label: "Cash" }, { value: "CARD", label: "Card" },
  { value: "CHEQUE", label: "Cheque" }, { value: "UPI", label: "UPI" }, { value: "OTHER", label: "Other" },
];
export const recordStatuses = [{ value: "ACTIVE", label: "Active" }, { value: "INACTIVE", label: "Inactive" }];
export const roles = [
  { value: "EMPLOYEE", label: "Employee" }, { value: "MANAGER", label: "Manager" }, { value: "ORGANIZATION_ADMIN", label: "Organization admin" },
];
