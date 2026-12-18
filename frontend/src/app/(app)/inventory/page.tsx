"use client";

import { ArrowLeftRight, Plus, SlidersHorizontal, Trash2, Warehouse as WarehouseIcon } from "lucide-react";
import { useSearchParams } from "next/navigation";
import { Suspense, useState } from "react";
import { DataTable } from "@/components/data-table";
import { FormDialog, type FieldSpec } from "@/components/form-dialog";
import { Button, Card, ConfirmButton, Modal, PageHeader } from "@/components/ui";
import { adjustmentSchema, transferSchema, warehouseSchema } from "@/features/schemas";
import { api } from "@/lib/api";
import { useApiMutation, useApiQuery, usePermission } from "@/lib/hooks";
import type { Page, Product, Warehouse } from "@/lib/types";
import { date, label, money } from "@/lib/utils";

type StockRow = { id: string; sku: string; name: string; minStock: number; quantity: number; value: number };
type Movement = { id: string; type: string; quantity: number; reference: string | null; note: string | null; createdAt: string; product: string; warehouse: string; userName: string | null };

function Warehouses({ items, canEdit }: { items: Warehouse[]; canEdit: boolean }) {
  const [open, setOpen] = useState(false);
  const remove = useApiMutation((id: string) => api(`/warehouses/${id}`, "DELETE"), "Warehouse deleted");
  return (
    <>
      <Button variant="outline" onClick={() => setOpen(true)}><WarehouseIcon />Warehouses</Button>
      <Modal open={open} onOpenChange={setOpen} title="Warehouses">
        <ul className="mb-4 divide-y">
          {items.map((w) => (
            <li key={w.id} className="flex items-center justify-between py-2 text-sm">
              <span>{w.name}<span className="ml-2 text-muted-foreground">{w.location}</span></span>
              {canEdit && (
                <ConfirmButton variant="ghost" size="icon" aria-label={`Delete ${w.name}`} destructive confirmLabel="Delete" title="Delete warehouse"
                  description="A warehouse can only be deleted when no stock or orders reference it." onConfirm={() => remove.mutate(w.id)}><Trash2 /></ConfirmButton>
              )}
            </li>
          ))}
        </ul>
        {canEdit && (
          <FormDialog title="Add warehouse" schema={warehouseSchema} fields={[{ name: "name", label: "Name" }, { name: "location", label: "Location" }]}
            defaults={{ name: "", location: "" }} successMessage="Warehouse created" onSubmit={(v) => api("/warehouses", "POST", v)}
            trigger={(o) => <Button size="sm" onClick={o}><Plus />Add warehouse</Button>} />
        )}
      </Modal>
    </>
  );
}

function Inventory() {
  const params = useSearchParams();
  const can = usePermission();
  const [tab, setTab] = useState<"stock" | "movements">("stock");
  const [lowStock, setLowStock] = useState(params.get("lowStock") === "true");
  const warehouses = useApiQuery<Warehouse[]>("/warehouses").data ?? [];
  const products = useApiQuery<Page<Product>>("/products?size=200&sort=name,asc").data?.items ?? [];
  const valuation = useApiQuery<{ units: number; costValue: number; retailValue: number }>("/inventory/valuation");
  const productOptions = [{ value: "", label: "Select a product" }, ...products.map((p) => ({ value: p.id, label: `${p.name} (${p.sku})` }))];
  const warehouseOptions = [{ value: "", label: "Select a warehouse" }, ...warehouses.map((w) => ({ value: w.id, label: w.name }))];
  const adjustFields: FieldSpec[] = [
    { name: "productId", label: "Product", type: "select", options: productOptions },
    { name: "warehouseId", label: "Warehouse", type: "select", options: warehouseOptions },
    { name: "quantity", label: "Quantity change", type: "number", placeholder: "e.g. 25 or -4" },
    { name: "note", label: "Reason", placeholder: "Cycle count, damaged goods…" },
  ];
  const transferFields: FieldSpec[] = [
    { name: "productId", label: "Product", type: "select", options: productOptions },
    { name: "fromWarehouseId", label: "From", type: "select", options: warehouseOptions },
    { name: "toWarehouseId", label: "To", type: "select", options: warehouseOptions },
    { name: "quantity", label: "Quantity", type: "number" },
    { name: "note", label: "Note (optional)" },
  ];

  return (
    <>
      <PageHeader title="Inventory" description="Stock on hand, movements and valuation.">
        <Warehouses items={warehouses} canEdit={can("INVENTORY_WRITE")} />
        {can("INVENTORY_WRITE") && (
          <>
            <FormDialog title="Transfer stock" schema={transferSchema} fields={transferFields} successMessage="Stock transferred" submitLabel="Transfer"
              defaults={{ productId: "", fromWarehouseId: "", toWarehouseId: "", quantity: "", note: "" }}
              onSubmit={(v) => api("/inventory/transfers", "POST", v)} trigger={(o) => <Button variant="outline" onClick={o}><ArrowLeftRight />Transfer</Button>} />
            <FormDialog title="Adjust stock" schema={adjustmentSchema} fields={adjustFields} successMessage="Stock adjusted"
              defaults={{ productId: "", warehouseId: "", quantity: "", note: "" }}
              onSubmit={(v) => api("/inventory/adjustments", "POST", v)} trigger={(o) => <Button onClick={o}><SlidersHorizontal />Adjust stock</Button>} />
          </>
        )}
      </PageHeader>
      <div className="mb-4 grid gap-4 sm:grid-cols-3">
        {[["Units on hand", valuation.data ? Number(valuation.data.units).toLocaleString() : "—"],
          ["Valuation at cost", valuation.data ? money(valuation.data.costValue) : "—"],
          ["Valuation at retail", valuation.data ? money(valuation.data.retailValue) : "—"]].map(([k, v]) => (
          <Card key={k} className="p-4"><p className="text-xs text-muted-foreground">{k}</p><p className="mt-1 text-xl font-semibold tabular-nums">{v}</p></Card>
        ))}
      </div>
      <div className="mb-3 flex gap-1">
        <Button size="sm" variant={tab === "stock" ? "default" : "ghost"} onClick={() => setTab("stock")}>Stock levels</Button>
        <Button size="sm" variant={tab === "movements" ? "default" : "ghost"} onClick={() => setTab("movements")}>Movement history</Button>
      </div>
      {tab === "stock" ? (
        <DataTable<StockRow> key="stock" path="/inventory" filters={{ lowStock }} searchPlaceholder="Search by name or SKU" initialSearch={params.get("q") ?? ""}
          empty={{ title: lowStock ? "No products are below their minimum level" : "No products found" }}
          toolbar={<label className="flex items-center gap-2 text-sm"><input type="checkbox" checked={lowStock} onChange={(e) => setLowStock(e.target.checked)} />Low stock only</label>}
          columns={[
            { header: "SKU", cell: ({ row }) => <span className="font-mono text-xs">{row.original.sku}</span> },
            { header: "Product", cell: ({ row }) => <span className="font-medium">{row.original.name}</span> },
            { header: "On hand", cell: ({ row }) => <span className={row.original.quantity < row.original.minStock ? "font-medium text-destructive" : ""}>{row.original.quantity}</span> },
            { header: "Minimum", accessorKey: "minStock" },
            { header: "Value at cost", cell: ({ row }) => money(row.original.value) },
          ]} />
      ) : (
        <DataTable<Movement> key="movements" path="/inventory/movements" empty={{ title: "No stock movements yet" }}
          columns={[
            { header: "Date", cell: ({ row }) => date(row.original.createdAt) },
            { header: "Product", accessorKey: "product" },
            { header: "Warehouse", accessorKey: "warehouse" },
            { header: "Type", cell: ({ row }) => label(row.original.type) },
            { header: "Change", cell: ({ row }) => <span className={row.original.quantity < 0 ? "text-destructive" : "text-success"}>{row.original.quantity > 0 ? "+" : ""}{row.original.quantity}</span> },
            { header: "Reference / note", cell: ({ row }) => [row.original.reference, row.original.note].filter(Boolean).join(" · ") || "—" },
            { header: "By", cell: ({ row }) => row.original.userName ?? "—" },
          ]} />
      )}
    </>
  );
}

export default function InventoryPage() {
  return <Suspense><Inventory /></Suspense>;
}
