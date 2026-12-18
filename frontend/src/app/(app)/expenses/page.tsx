"use client";

import { Pencil, Plus, Trash2 } from "lucide-react";
import { DataTable } from "@/components/data-table";
import { FormDialog, type FieldSpec } from "@/components/form-dialog";
import { Button, ConfirmButton, PageHeader } from "@/components/ui";
import { expenseSchema } from "@/features/schemas";
import { api } from "@/lib/api";
import { useApiMutation, usePermission } from "@/lib/hooks";
import { date, money, today } from "@/lib/utils";

type Row = { id: string; category: string; description: string; amount: number; expenseDate: string; reference: string | null };

const fields: FieldSpec[] = [
  { name: "category", label: "Category", placeholder: "Rent, Payroll, Utilities…" }, { name: "description", label: "Description" },
  { name: "amount", label: "Amount", type: "number" }, { name: "expenseDate", label: "Date", type: "date" },
  { name: "reference", label: "Supplier invoice or reference" },
];

export default function ExpensesPage() {
  const can = usePermission();
  const remove = useApiMutation((id: string) => api(`/expenses/${id}`, "DELETE"), "Expense deleted");
  return (
    <>
      <PageHeader title="Expenses" description="Operating costs that feed net profit and anomaly detection.">
        {can("EXPENSE_WRITE") && (
          <FormDialog title="Add expense" schema={expenseSchema} fields={fields} successMessage="Expense recorded"
            defaults={{ category: "", description: "", amount: "", expenseDate: today(), reference: "" }}
            onSubmit={(v) => api("/expenses", "POST", v)} trigger={(open) => <Button onClick={open}><Plus />Add expense</Button>} />
        )}
      </PageHeader>
      <DataTable<Row> path="/expenses" searchPlaceholder="Search expenses" empty={{ title: "No expenses found" }}
        columns={[
          { header: "Date", cell: ({ row }) => date(row.original.expenseDate) },
          { header: "Category", accessorKey: "category" },
          { header: "Description", cell: ({ row }) => <span className="font-medium">{row.original.description}</span> },
          { header: "Reference", cell: ({ row }) => row.original.reference ?? "—" },
          { header: "Amount", cell: ({ row }) => <span className="tabular-nums">{money(row.original.amount)}</span> },
          { id: "actions", header: "", cell: ({ row }) => can("EXPENSE_WRITE") && (
            <div className="flex justify-end gap-1">
              <FormDialog title="Edit expense" schema={expenseSchema} fields={fields} successMessage="Expense updated"
                defaults={{ ...row.original, reference: row.original.reference ?? "" }}
                onSubmit={(v) => api(`/expenses/${row.original.id}`, "PUT", v)}
                trigger={(open) => <Button variant="ghost" size="icon" aria-label="Edit expense" onClick={open}><Pencil /></Button>} />
              <ConfirmButton variant="ghost" size="icon" aria-label="Delete expense" destructive confirmLabel="Delete" title="Delete expense"
                description="This permanently removes the expense record." onConfirm={() => remove.mutate(row.original.id)}><Trash2 /></ConfirmButton>
            </div>
          ) },
        ]} />
    </>
  );
}
