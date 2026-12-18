"use client";

import { AlertTriangle, Download, Receipt, Trash2 } from "lucide-react";
import Link from "next/link";
import { useParams, useRouter } from "next/navigation";
import { toast } from "sonner";
import { FormDialog } from "@/components/form-dialog";
import { Button, Card, ConfirmButton, ErrorState, PageHeader, Skeleton, StatusBadge } from "@/components/ui";
import { expenseSchema } from "@/features/schemas";
import { api, download } from "@/lib/api";
import { useApiMutation, useApiQuery, usePermission } from "@/lib/hooks";
import { label, today } from "@/lib/utils";

type Doc = {
  id: string; filename: string; status: string; docType: string; summary: string | null; text: string | null;
  extractionMethod: string; duplicateOf: string | null;
  extraction: {
    fields?: Record<string, string | number | null>;
    lineItems?: { description: string; quantity: number; unitPrice: number; amount: number }[];
    entities?: Record<string, string[]>;
    missingFields?: string[];
    note?: string;
  };
};

const fieldLabels: Record<string, string> = {
  invoiceNumber: "Invoice number", invoiceDate: "Invoice date", supplierName: "Supplier", customerName: "Customer", taxAmount: "Tax amount", totalAmount: "Total amount",
};

export default function DocumentPage() {
  const { id } = useParams<{ id: string }>();
  const router = useRouter();
  const can = usePermission();
  const query = useApiQuery<Doc>(`/documents/${id}`);
  const remove = useApiMutation(() => api(`/documents/${id}`, "DELETE"), "Document deleted", () => router.replace("/documents"));
  if (query.isError) return <ErrorState error={query.error} retry={() => query.refetch()} />;
  if (query.isPending) return <Skeleton className="h-64" />;
  const d = query.data, x = d.extraction, f = x.fields ?? {};
  const isoDate = typeof f.invoiceDate === "string" && /^\d{4}-\d{2}-\d{2}$/.test(f.invoiceDate) ? f.invoiceDate : today();
  return (
    <>
      <PageHeader title={d.filename} description={label(d.docType)}>
        <Button variant="outline" onClick={() => download(`/documents/${id}/file`, d.filename).catch((e: Error) => toast.error(e.message))}><Download />Download</Button>
        {can("EXPENSE_WRITE") && d.status === "PROCESSED" && (
          <FormDialog title="Create expense" description="Check every value against the document. Nothing is recorded until you save."
            schema={expenseSchema} successMessage="Expense created" submitLabel="Create expense"
            fields={[{ name: "category", label: "Category" }, { name: "description", label: "Description" }, { name: "amount", label: "Amount", type: "number" }, { name: "expenseDate", label: "Date", type: "date" }, { name: "reference", label: "Invoice number / reference" }]}
            defaults={{ category: "Supplier invoice", description: f.supplierName ? `Invoice from ${f.supplierName}` : d.filename, amount: f.totalAmount ?? "", expenseDate: isoDate, reference: f.invoiceNumber ?? "" }}
            onSubmit={(v) => api(`/documents/${id}/expense`, "POST", v)}
            trigger={(open) => <Button onClick={open}><Receipt />Review and create expense</Button>} />
        )}
        {can("DOCUMENT_WRITE") && (
          <ConfirmButton variant="outline" destructive confirmLabel="Delete" title="Delete document" description="The file, its extracted text and its search index will be permanently removed." onConfirm={() => remove.mutate(undefined)}><Trash2 />Delete</ConfirmButton>
        )}
      </PageHeader>
      {d.duplicateOf && (
        <div className="mb-4 flex items-center gap-2 rounded-lg bg-destructive/10 px-4 py-2 text-sm text-destructive">
          <AlertTriangle className="size-4" />This looks like a duplicate of <Link className="font-medium underline" href={`/documents/${d.duplicateOf}`}>an earlier upload</Link>.
        </div>
      )}
      <div className="grid gap-4 xl:grid-cols-2">
        <div className="space-y-4">
          <Card className="space-y-3 p-5 text-sm">
            <div className="flex items-center justify-between"><h2 className="font-semibold">Summary</h2><StatusBadge value={d.status} /></div>
            <p className="text-muted-foreground">{d.summary}</p>
            {x.note && <p className="text-xs text-warning">{x.note}</p>}
            <p className="text-xs text-muted-foreground">Extraction method: {d.extractionMethod}</p>
          </Card>
          <Card className="p-5 text-sm">
            <h2 className="mb-3 font-semibold">Extracted fields</h2>
            <dl className="grid grid-cols-2 gap-3">
              {Object.entries(fieldLabels).map(([key, name]) => (
                <div key={key}>
                  <dt className="text-xs text-muted-foreground">{name}</dt>
                  <dd className={x.missingFields?.includes(key) ? "text-destructive" : "font-medium"}>{f[key] ?? (x.missingFields?.includes(key) ? "Missing" : "—")}</dd>
                </div>
              ))}
            </dl>
            {!!x.lineItems?.length && (
              <table className="mt-4 w-full text-xs">
                <thead><tr className="border-b text-left text-muted-foreground"><th className="py-1.5">Item</th><th>Qty</th><th>Unit</th><th className="text-right">Amount</th></tr></thead>
                <tbody>{x.lineItems.map((l, i) => <tr key={i} className="border-b last:border-0"><td className="py-1.5">{l.description}</td><td>{l.quantity}</td><td>{l.unitPrice}</td><td className="text-right">{l.amount}</td></tr>)}</tbody>
              </table>
            )}
            {x.entities && Object.entries(x.entities).filter(([, v]) => v?.length).map(([k, v]) => (
              <p key={k} className="mt-3 text-xs"><span className="text-muted-foreground">{label(k)}: </span>{v.join(", ")}</p>
            ))}
          </Card>
        </div>
        <Card className="p-5">
          <h2 className="mb-3 text-sm font-semibold">Extracted text</h2>
          <pre className="max-h-[32rem] overflow-auto whitespace-pre-wrap text-xs text-muted-foreground">{d.text || "No text was extracted."}</pre>
        </Card>
      </div>
    </>
  );
}
