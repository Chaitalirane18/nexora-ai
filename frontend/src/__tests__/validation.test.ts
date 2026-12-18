import { describe, expect, it } from "vitest";
import { orderSchema, orderTotals } from "@/features/orders/order-form";
import { customerSchema, loginSchema, paymentSchema, productSchema } from "@/features/schemas";

describe("form validation", () => {
  it("requires a valid login email", () => {
    expect(loginSchema.safeParse({ email: "nope", password: "whatever1" }).success).toBe(false);
  });
  it("requires a customer name", () => {
    expect(customerSchema.safeParse({ name: "", email: "", phone: "", company: "", address: "", status: "ACTIVE" }).success).toBe(false);
  });
  it("rejects negative product prices", () => {
    expect(productSchema.safeParse({ sku: "A1", name: "Widget", categoryId: "", supplierId: "", costPrice: -1, salePrice: 5, minStock: 0, description: "" }).success).toBe(false);
  });
  it("rejects a zero payment", () => {
    expect(paymentSchema.safeParse({ amount: 0, method: "CASH", paymentDate: "2026-01-01", reference: "", notes: "" }).success).toBe(false);
  });
  it("requires at least one order line with a positive quantity", () => {
    const base = { partyId: "c", warehouseId: "w", orderDate: "2026-01-01", expectedDate: "", discount: 0, taxRate: 0, notes: "" };
    expect(orderSchema.safeParse({ ...base, items: [] }).success).toBe(false);
    expect(orderSchema.safeParse({ ...base, items: [{ productId: "p", quantity: 0, price: 1 }] }).success).toBe(false);
    expect(orderSchema.safeParse({ ...base, items: [{ productId: "p", quantity: 2, price: 1 }] }).success).toBe(true);
  });
  it("applies tax after the discount", () => {
    expect(orderTotals([{ quantity: 3, price: 100 }], 50, 10)).toEqual({ subtotal: 300, tax: 25, total: 275 });
  });
});
