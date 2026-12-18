"use client";

import { Pencil, Plus, Trash2 } from "lucide-react";
import Link from "next/link";
import { useState } from "react";
import { DataTable } from "@/components/data-table";
import { FormDialog, type FieldSpec } from "@/components/form-dialog";
import { Button, ConfirmButton, PageHeader, Select, StatusBadge } from "@/components/ui";
import { recordStatuses, supplierSchema } from "@/features/schemas";
import { api } from "@/lib/api";
import { useApiMutation, usePermission } from "@/lib/hooks";
import type { Supplier } from "@/lib/types";

const fields: FieldSpec[] = [
  { name: "name", label: "Company name" }, { name: "contactPerson", label: "Contact person" },
  { name: "email", label: "Email", type: "email" }, { name: "phone", label: "Phone" },
  { name: "address", label: "Address", type: "textarea" },
  { name: "status", label: "Status", type: "select", options: recordStatuses },
];
const empty = { name: "", contactPerson: "", email: "", phone: "", address: "", status: "ACTIVE" };

export default function SuppliersPage() {
  const can = usePermission();
  const [status, setStatus] = useState("");
  const remove = useApiMutation((id: string) => api(`/suppliers/${id}`, "DELETE"), "Supplier deleted");
  return (
    <>
      <PageHeader title="Suppliers" description="Vendors you purchase from, with delivery performance.">
        {can("SUPPLIER_WRITE") && (
          <FormDialog title="Register supplier" schema={supplierSchema} fields={fields} defaults={empty} successMessage="Supplier created"
            onSubmit={(v) => api("/suppliers", "POST", v)}
            trigger={(open) => <Button onClick={open}><Plus />Register supplier</Button>} />
        )}
      </PageHeader>
      <DataTable<Supplier> path="/suppliers" filters={{ status }} searchPlaceholder="Search suppliers"
        empty={{ title: "No suppliers found", description: "Suppliers you register will appear here." }}
        toolbar={
          <Select className="w-auto" aria-label="Filter by status" value={status} onChange={(e) => setStatus(e.target.value)}>
            <option value="">All statuses</option>
            {recordStatuses.map((s) => <option key={s.value} value={s.value}>{s.label}</option>)}
          </Select>
        }
        columns={[
          { header: "Name", cell: ({ row }) => <Link className="font-medium text-primary" href={`/suppliers/${row.original.id}`}>{row.original.name}</Link> },
          { header: "Contact", cell: ({ row }) => row.original.contactPerson ?? "—" },
          { header: "Email", cell: ({ row }) => row.original.email ?? "—" },
          { header: "Phone", cell: ({ row }) => row.original.phone ?? "—" },
          { header: "Status", cell: ({ row }) => <StatusBadge value={row.original.status} /> },
          { id: "actions", header: "", cell: ({ row }) => (
            <div className="flex justify-end gap-1">
              {can("SUPPLIER_WRITE") && (
                <FormDialog title="Edit supplier" schema={supplierSchema} fields={fields} successMessage="Supplier updated"
                  defaults={Object.fromEntries(Object.keys(empty).map((k) => [k, row.original[k as keyof Supplier] ?? ""]))}
                  onSubmit={(v) => api(`/suppliers/${row.original.id}`, "PUT", v)}
                  trigger={(open) => <Button variant="ghost" size="icon" aria-label={`Edit ${row.original.name}`} onClick={open}><Pencil /></Button>} />
              )}
              {can("SUPPLIER_DELETE") && (
                <ConfirmButton variant="ghost" size="icon" aria-label={`Delete ${row.original.name}`} destructive confirmLabel="Delete"
                  title="Delete supplier" description={`${row.original.name} will be removed from your lists. Past purchase orders are kept.`}
                  onConfirm={() => remove.mutate(row.original.id)}><Trash2 /></ConfirmButton>
              )}
            </div>
          ) },
        ]} />
    </>
  );
}
