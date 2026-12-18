"use client";

import { Pencil, Plus, Tags, Trash2 } from "lucide-react";
import { useState } from "react";
import { DataTable } from "@/components/data-table";
import { FormDialog, type FieldSpec } from "@/components/form-dialog";
import { Button, ConfirmButton, Modal, PageHeader, Select } from "@/components/ui";
import { categorySchema, productSchema } from "@/features/schemas";
import { api } from "@/lib/api";
import { useApiMutation, useApiQuery, usePermission } from "@/lib/hooks";
import type { Category, Page, Product, Supplier } from "@/lib/types";
import { money } from "@/lib/utils";

const categoryFields: FieldSpec[] = [{ name: "name", label: "Name" }, { name: "description", label: "Description", type: "textarea" }];

function Categories({ categories, canEdit }: { categories: Category[]; canEdit: boolean }) {
  const [open, setOpen] = useState(false);
  const remove = useApiMutation((id: string) => api(`/categories/${id}`, "DELETE"), "Category deleted");
  return (
    <>
      <Button variant="outline" onClick={() => setOpen(true)}><Tags />Categories</Button>
      <Modal open={open} onOpenChange={setOpen} title="Product categories">
        <ul className="mb-4 divide-y">
          {categories.length === 0 && <li className="py-3 text-sm text-muted-foreground">No categories yet.</li>}
          {categories.map((c) => (
            <li key={c.id} className="flex items-center justify-between py-1.5 text-sm">
              {c.name}
              {canEdit && (
                <span className="flex">
                  <FormDialog title="Edit category" schema={categorySchema} fields={categoryFields} successMessage="Category updated"
                    defaults={{ name: c.name, description: c.description ?? "" }} onSubmit={(v) => api(`/categories/${c.id}`, "PUT", v)}
                    trigger={(o) => <Button variant="ghost" size="icon" aria-label={`Edit ${c.name}`} onClick={o}><Pencil /></Button>} />
                  <ConfirmButton variant="ghost" size="icon" aria-label={`Delete ${c.name}`} destructive confirmLabel="Delete" title="Delete category"
                    description="A category can only be deleted when no products use it." onConfirm={() => remove.mutate(c.id)}><Trash2 /></ConfirmButton>
                </span>
              )}
            </li>
          ))}
        </ul>
        {canEdit && (
          <FormDialog title="Add category" schema={categorySchema} fields={categoryFields} defaults={{ name: "", description: "" }} successMessage="Category created"
            onSubmit={(v) => api("/categories", "POST", v)} trigger={(o) => <Button size="sm" onClick={o}><Plus />Add category</Button>} />
        )}
      </Modal>
    </>
  );
}

export default function ProductsPage() {
  const can = usePermission();
  const [categoryId, setCategoryId] = useState("");
  const categories = useApiQuery<Category[]>("/categories").data ?? [];
  const suppliers = useApiQuery<Page<Supplier>>("/suppliers?size=200&sort=name,asc", can("SUPPLIER_READ")).data?.items ?? [];
  const remove = useApiMutation((id: string) => api(`/products/${id}`, "DELETE"), "Product deleted");
  const fields: FieldSpec[] = [
    { name: "sku", label: "SKU" }, { name: "name", label: "Name" },
    { name: "categoryId", label: "Category", type: "select", options: [{ value: "", label: "Uncategorised" }, ...categories.map((c) => ({ value: c.id, label: c.name }))] },
    { name: "supplierId", label: "Preferred supplier", type: "select", options: [{ value: "", label: "None" }, ...suppliers.map((s) => ({ value: s.id, label: s.name }))] },
    { name: "costPrice", label: "Cost price", type: "number" }, { name: "salePrice", label: "Sale price", type: "number" },
    { name: "minStock", label: "Minimum stock level", type: "number" },
    { name: "description", label: "Description", type: "textarea" },
  ];
  const empty = { sku: "", name: "", categoryId: "", supplierId: "", costPrice: "", salePrice: "", minStock: 0, description: "" };
  return (
    <>
      <PageHeader title="Products" description="Catalog, pricing and minimum stock levels.">
        <Categories categories={categories} canEdit={can("PRODUCT_WRITE")} />
        {can("PRODUCT_WRITE") && (
          <FormDialog title="Add product" schema={productSchema} fields={fields} defaults={empty} successMessage="Product created"
            onSubmit={(v) => api("/products", "POST", v)} trigger={(open) => <Button onClick={open}><Plus />Add product</Button>} />
        )}
      </PageHeader>
      <DataTable<Product> path="/products" filters={{ categoryId }} searchPlaceholder="Search by name or SKU"
        empty={{ title: "No products found", description: "Products you add will appear here." }}
        toolbar={
          <Select className="w-auto" aria-label="Filter by category" value={categoryId} onChange={(e) => setCategoryId(e.target.value)}>
            <option value="">All categories</option>
            {categories.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
          </Select>
        }
        columns={[
          { header: "SKU", cell: ({ row }) => <span className="font-mono text-xs">{row.original.sku}</span> },
          { header: "Name", cell: ({ row }) => <span className="font-medium">{row.original.name}</span> },
          { header: "Category", cell: ({ row }) => row.original.category ?? "—" },
          { header: "Cost", cell: ({ row }) => money(row.original.costPrice) },
          { header: "Price", cell: ({ row }) => money(row.original.salePrice) },
          { header: "In stock", cell: ({ row }) => <span className={row.original.stock < row.original.minStock ? "font-medium text-destructive" : ""}>{row.original.stock}</span> },
          { header: "Minimum", cell: ({ row }) => row.original.minStock },
          { id: "actions", header: "", cell: ({ row }) => can("PRODUCT_WRITE") && (
            <div className="flex justify-end gap-1">
              <FormDialog title="Edit product" schema={productSchema} fields={fields} successMessage="Product updated"
                defaults={Object.fromEntries(Object.keys(empty).map((k) => [k, row.original[k as keyof Product] ?? ""]))}
                onSubmit={(v) => api(`/products/${row.original.id}`, "PUT", v)}
                trigger={(open) => <Button variant="ghost" size="icon" aria-label={`Edit ${row.original.name}`} onClick={open}><Pencil /></Button>} />
              <ConfirmButton variant="ghost" size="icon" aria-label={`Delete ${row.original.name}`} destructive confirmLabel="Delete"
                title="Delete product" description={`${row.original.name} will be removed from the catalog. Its order history is kept.`}
                onConfirm={() => remove.mutate(row.original.id)}><Trash2 /></ConfirmButton>
            </div>
          ) },
        ]} />
    </>
  );
}
