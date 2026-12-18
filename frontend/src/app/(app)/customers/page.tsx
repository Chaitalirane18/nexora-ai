"use client";

import { Download, Pencil, Plus, Trash2 } from "lucide-react";
import Link from "next/link";
import { useState } from "react";
import { toast } from "sonner";
import { DataTable } from "@/components/data-table";
import { FormDialog, type FieldSpec } from "@/components/form-dialog";
import { Button, ConfirmButton, PageHeader, Select, StatusBadge } from "@/components/ui";
import { customerSchema, recordStatuses } from "@/features/schemas";
import { api, download, qs } from "@/lib/api";
import { useApiMutation, usePermission } from "@/lib/hooks";
import type { Customer } from "@/lib/types";

const fields: FieldSpec[] = [
  { name: "name", label: "Name" }, { name: "company", label: "Company" },
  { name: "email", label: "Email", type: "email" }, { name: "phone", label: "Phone" },
  { name: "address", label: "Address", type: "textarea" },
  { name: "status", label: "Status", type: "select", options: recordStatuses },
];
const empty = { name: "", company: "", email: "", phone: "", address: "", status: "ACTIVE" };

export default function CustomersPage() {
  const can = usePermission();
  const [status, setStatus] = useState("");
  const remove = useApiMutation((id: string) => api(`/customers/${id}`, "DELETE"), "Customer deleted");
  return (
    <>
      <PageHeader title="Customers" description="Accounts you sell to, with their orders and balances.">
        <Button variant="outline" onClick={() => download("/customers/export" + qs({ status }), "customers.csv").catch((e: Error) => toast.error(e.message))}><Download />Export CSV</Button>
        {can("CUSTOMER_WRITE") && (
          <FormDialog title="Add customer" schema={customerSchema} fields={fields} defaults={empty} successMessage="Customer created"
            onSubmit={(v) => api("/customers", "POST", v)}
            trigger={(open) => <Button onClick={open}><Plus />Add customer</Button>} />
        )}
      </PageHeader>
      <DataTable<Customer> path="/customers" filters={{ status }} searchPlaceholder="Search customers"
        empty={{ title: "No customers found", description: "Customers you add will appear here." }}
        toolbar={
          <Select className="w-auto" aria-label="Filter by status" value={status} onChange={(e) => setStatus(e.target.value)}>
            <option value="">All statuses</option>
            {recordStatuses.map((s) => <option key={s.value} value={s.value}>{s.label}</option>)}
          </Select>
        }
        columns={[
          { header: "Name", cell: ({ row }) => <Link className="font-medium text-primary" href={`/customers/${row.original.id}`}>{row.original.name}</Link> },
          { header: "Company", cell: ({ row }) => row.original.company ?? "—" },
          { header: "Email", cell: ({ row }) => row.original.email ?? "—" },
          { header: "Phone", cell: ({ row }) => row.original.phone ?? "—" },
          { header: "Status", cell: ({ row }) => <StatusBadge value={row.original.status} /> },
          { id: "actions", header: "", cell: ({ row }) => (
            <div className="flex justify-end gap-1">
              {can("CUSTOMER_WRITE") && (
                <FormDialog title="Edit customer" schema={customerSchema} fields={fields} successMessage="Customer updated"
                  defaults={Object.fromEntries(Object.keys(empty).map((k) => [k, row.original[k as keyof Customer] ?? ""]))}
                  onSubmit={(v) => api(`/customers/${row.original.id}`, "PUT", v)}
                  trigger={(open) => <Button variant="ghost" size="icon" aria-label={`Edit ${row.original.name}`} onClick={open}><Pencil /></Button>} />
              )}
              {can("CUSTOMER_DELETE") && (
                <ConfirmButton variant="ghost" size="icon" aria-label={`Delete ${row.original.name}`} destructive confirmLabel="Delete"
                  title="Delete customer" description={`${row.original.name} will be removed from your lists. Past orders and invoices are kept.`}
                  onConfirm={() => remove.mutate(row.original.id)}><Trash2 /></ConfirmButton>
              )}
            </div>
          ) },
        ]} />
    </>
  );
}
