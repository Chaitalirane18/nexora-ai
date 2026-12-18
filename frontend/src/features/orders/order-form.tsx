"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { Plus, Trash2 } from "lucide-react";
import { useRouter } from "next/navigation";
import { useFieldArray, useForm, useWatch } from "react-hook-form";
import { z } from "zod";
import { Button, Card, Field, Input, PageHeader, Select, Textarea } from "@/components/ui";
import { api } from "@/lib/api";
import { useApiMutation, useApiQuery } from "@/lib/hooks";
import type { Named, Page, Product, Warehouse } from "@/lib/types";
import { money, today } from "@/lib/utils";

export const orderSchema = z.object({
  partyId: z.string().min(1, "This field is required"),
  warehouseId: z.string().min(1, "Choose a warehouse"),
  orderDate: z.string().min(1, "Choose a date"),
  expectedDate: z.string(),
  discount: z.coerce.number().min(0, "Cannot be negative"),
  taxRate: z.coerce.number().min(0, "Cannot be negative").max(100, "Cannot exceed 100"),
  notes: z.string().max(1000),
  items: z.array(z.object({
    productId: z.string().min(1, "Choose a product"),
    quantity: z.coerce.number().int("Whole units only").positive("At least 1"),
    price: z.coerce.number().min(0, "Cannot be negative"),
  })).min(1, "Add at least one product"),
});
type Values = z.infer<typeof orderSchema>;

export function orderTotals(items: { quantity: unknown; price: unknown }[], discount: unknown, taxRate: unknown) {
  const cents = (v: number) => Math.round(v * 100) / 100;
  const subtotal = cents(items.reduce((sum, i) => sum + (Number(i.quantity) || 0) * (Number(i.price) || 0), 0));
  const taxable = subtotal - (Number(discount) || 0);
  const tax = cents((taxable * (Number(taxRate) || 0)) / 100);
  return { subtotal, tax, total: cents(taxable + tax) };
}

export function OrderForm({ kind }: { kind: "sales" | "purchase" }) {
  const sales = kind === "sales";
  const router = useRouter();
  const parties = useApiQuery<Page<Named>>(`/${sales ? "customers" : "suppliers"}?size=200&sort=name,asc`).data?.items ?? [];
  const products = useApiQuery<Page<Product>>("/products?size=200&sort=name,asc").data?.items ?? [];
  const warehouses = useApiQuery<Warehouse[]>("/warehouses").data ?? [];
  const form = useForm<z.input<typeof orderSchema>, unknown, Values>({
    resolver: zodResolver(orderSchema),
    defaultValues: { partyId: "", warehouseId: "", orderDate: today(), expectedDate: "", discount: 0, taxRate: 0, notes: "", items: [{ productId: "", quantity: 1, price: 0 }] },
  });
  const { fields, append, remove } = useFieldArray({ control: form.control, name: "items" });
  const watched = useWatch({ control: form.control });
  const totals = orderTotals((watched.items ?? []) as Values["items"], sales ? watched.discount : 0, watched.taxRate);

  const save = useApiMutation((v: Values) => {
    const items = v.items.map((i) => ({ productId: i.productId, quantity: i.quantity, [sales ? "unitPrice" : "unitCost"]: i.price }));
    const common = { warehouseId: v.warehouseId, orderDate: v.orderDate, taxRate: v.taxRate, notes: v.notes || null, items };
    return api<{ id: string }>(sales ? "/sales-orders" : "/purchase-orders", "POST", sales
      ? { ...common, customerId: v.partyId, discount: v.discount }
      : { ...common, supplierId: v.partyId, expectedDate: v.expectedDate || null });
  }, "Draft order created", (order) => router.push(`/${sales ? "sales" : "purchases"}/${order.id}`));

  const errors = form.formState.errors;
  return (
    <form noValidate onSubmit={form.handleSubmit((v) => save.mutate(v))}>
      <PageHeader title={sales ? "New sales order" : "New purchase order"} description={sales ? "Stock is deducted when the order is confirmed." : "Stock is added when goods are received against the approved order."} />
      <div className="grid gap-4 xl:grid-cols-3">
        <div className="space-y-4 xl:col-span-2">
          <Card className="grid gap-4 p-5 sm:grid-cols-2">
            <Field label={sales ? "Customer" : "Supplier"} error={errors.partyId?.message}>
              <Select {...form.register("partyId")}>
                <option value="">Select…</option>
                {parties.map((p) => <option key={p.id} value={p.id}>{p.name}</option>)}
              </Select>
            </Field>
            <Field label="Warehouse" error={errors.warehouseId?.message}>
              <Select {...form.register("warehouseId")}>
                <option value="">Select…</option>
                {warehouses.map((w) => <option key={w.id} value={w.id}>{w.name}</option>)}
              </Select>
            </Field>
            <Field label="Order date" error={errors.orderDate?.message}><Input type="date" {...form.register("orderDate")} /></Field>
            {!sales && <Field label="Expected delivery (optional)"><Input type="date" {...form.register("expectedDate")} /></Field>}
          </Card>
          <Card className="p-5">
            <h2 className="mb-3 text-sm font-semibold">Products</h2>
            <div className="space-y-3">
              {fields.map((f, i) => (
                <div key={f.id} className="grid grid-cols-[1fr_6rem_8rem_2.25rem] items-start gap-2">
                  <Field label="Product" error={errors.items?.[i]?.productId?.message}>
                    <Select {...form.register(`items.${i}.productId`, {
                      onChange: (e) => {
                        const p = products.find((x) => x.id === e.target.value);
                        if (p) form.setValue(`items.${i}.price`, sales ? p.salePrice : p.costPrice);
                      },
                    })}>
                      <option value="">Select…</option>
                      {products.map((p) => <option key={p.id} value={p.id}>{p.name} ({p.stock} in stock)</option>)}
                    </Select>
                  </Field>
                  <Field label="Qty" error={errors.items?.[i]?.quantity?.message}><Input type="number" min={1} {...form.register(`items.${i}.quantity`)} /></Field>
                  <Field label={sales ? "Unit price" : "Unit cost"} error={errors.items?.[i]?.price?.message}><Input type="number" step="any" min={0} {...form.register(`items.${i}.price`)} /></Field>
                  <Button variant="ghost" size="icon" className="mt-6" aria-label="Remove line" disabled={fields.length === 1} onClick={() => remove(i)}><Trash2 /></Button>
                </div>
              ))}
            </div>
            <Button variant="outline" size="sm" className="mt-4" onClick={() => append({ productId: "", quantity: 1, price: 0 })}><Plus />Add product</Button>
          </Card>
        </div>
        <Card className="h-fit space-y-4 p-5">
          {sales && <Field label="Discount" error={errors.discount?.message}><Input type="number" step="any" min={0} {...form.register("discount")} /></Field>}
          <Field label="Tax rate (%)" error={errors.taxRate?.message}><Input type="number" step="any" min={0} {...form.register("taxRate")} /></Field>
          <Field label="Notes"><Textarea {...form.register("notes")} /></Field>
          <dl className="space-y-1.5 border-t pt-4 text-sm tabular-nums">
            <div className="flex justify-between"><dt className="text-muted-foreground">Subtotal</dt><dd>{money(totals.subtotal)}</dd></div>
            <div className="flex justify-between"><dt className="text-muted-foreground">Tax</dt><dd>{money(totals.tax)}</dd></div>
            <div className="flex justify-between text-base font-semibold"><dt>Total</dt><dd data-testid="order-total">{money(totals.total)}</dd></div>
          </dl>
          <Button type="submit" className="w-full" loading={save.isPending}>Save draft</Button>
        </Card>
      </div>
    </form>
  );
}
