"use client";

import { CreditCard, Download } from "lucide-react";
import { useSearchParams } from "next/navigation";
import { Suspense, useState } from "react";
import { toast } from "sonner";
import { DataTable } from "@/components/data-table";
import { FormDialog, type FieldSpec } from "@/components/form-dialog";
import { Button, PageHeader, StatusBadge } from "@/components/ui";
import { paymentMethods, paymentSchema } from "@/features/schemas";
import { api, download } from "@/lib/api";
import { usePermission } from "@/lib/hooks";
import { date, money, today } from "@/lib/utils";

type Row = { id: string; number: string; status: string; issueDate: string; dueDate: string; total: number; outstanding: number; customer: string; overdue: boolean };

const fields: FieldSpec[] = [
  { name: "amount", label: "Amount", type: "number" },
  { name: "method", label: "Method", type: "select", options: paymentMethods },
  { name: "paymentDate", label: "Payment date", type: "date" },
  { name: "reference", label: "Reference (never a card number)" },
  { name: "notes", label: "Notes", type: "textarea" },
];

function Invoices() {
  const can = usePermission();
  const [outstanding, setOutstanding] = useState(useSearchParams().get("outstanding") === "true");
  return (
    <>
      <PageHeader title="Invoices" description="Invoices are generated from confirmed sales orders." />
      <DataTable<Row> path="/invoices" filters={{ outstanding }} searchPlaceholder="Search invoice or customer"
        empty={{ title: "No invoices found" }}
        toolbar={<label className="flex items-center gap-2 text-sm"><input type="checkbox" checked={outstanding} onChange={(e) => setOutstanding(e.target.checked)} />Outstanding only</label>}
        columns={[
          { header: "Invoice", cell: ({ row }) => <span className="font-medium">{row.original.number}</span> },
          { header: "Customer", accessorKey: "customer" },
          { header: "Issued", cell: ({ row }) => date(row.original.issueDate) },
          { header: "Due", cell: ({ row }) => date(row.original.dueDate) },
          { header: "Status", cell: ({ row }) => <StatusBadge value={row.original.overdue ? "OVERDUE" : row.original.status} /> },
          { header: "Total", cell: ({ row }) => <span className="tabular-nums">{money(row.original.total)}</span> },
          { header: "Balance", cell: ({ row }) => <span className="tabular-nums">{money(row.original.status === "VOID" ? 0 : row.original.outstanding)}</span> },
          { id: "actions", header: "", cell: ({ row }) => (
            <div className="flex justify-end gap-1">
              <Button variant="ghost" size="icon" aria-label={`Download ${row.original.number}`} onClick={() => download(`/invoices/${row.original.id}/pdf`, `${row.original.number}.pdf`).catch((e: Error) => toast.error(e.message))}><Download /></Button>
              {can("PAYMENT_WRITE") && (row.original.status === "UNPAID" || row.original.status === "PARTIALLY_PAID") && (
                <FormDialog title={`Record payment for ${row.original.number}`} description={`Outstanding balance: ${money(row.original.outstanding)}`}
                  schema={paymentSchema} fields={fields} successMessage="Payment recorded" submitLabel="Record payment"
                  defaults={{ amount: row.original.outstanding, method: "BANK_TRANSFER", paymentDate: today(), reference: "", notes: "" }}
                  onSubmit={(v) => api("/payments", "POST", { ...v, invoiceId: row.original.id })}
                  trigger={(open) => <Button variant="ghost" size="icon" aria-label={`Record payment for ${row.original.number}`} onClick={open}><CreditCard /></Button>} />
              )}
            </div>
          ) },
        ]} />
    </>
  );
}

export default function InvoicesPage() {
  return <Suspense><Invoices /></Suspense>;
}
