"use client";

import { Check, Download, FileText, XCircle } from "lucide-react";
import { useParams } from "next/navigation";
import { toast } from "sonner";
import { Button, Card, ConfirmButton, ErrorState, PageHeader, Skeleton, StatusBadge } from "@/components/ui";
import { api, download } from "@/lib/api";
import { useApiMutation, useApiQuery, usePermission } from "@/lib/hooks";
import type { SalesOrder } from "@/lib/types";
import { date, money } from "@/lib/utils";

export default function SalesOrderPage() {
  const { id } = useParams<{ id: string }>();
  const can = usePermission();
  const query = useApiQuery<SalesOrder>(`/sales-orders/${id}`);
  const confirm = useApiMutation(() => api(`/sales-orders/${id}/confirm`, "POST"), "Order confirmed and stock deducted");
  const cancel = useApiMutation(() => api(`/sales-orders/${id}/cancel`, "POST"), "Order cancelled");
  const invoice = useApiMutation(() => api(`/sales-orders/${id}/invoice`, "POST", { dueInDays: 30 }), "Invoice generated");
  if (query.isError) return <ErrorState error={query.error} retry={() => query.refetch()} />;
  if (query.isPending) return <Skeleton className="h-64" />;
  const o = query.data;
  const write = can("SALES_WRITE");
  return (
    <>
      <PageHeader title={o.number} description={`${o.customer} · ${date(o.orderDate)} · ${o.warehouse}`}>
        {write && o.status === "DRAFT" && (
          <ConfirmButton title="Confirm order" description="The ordered quantities will be deducted from stock." onConfirm={() => confirm.mutate(undefined)}><Check />Confirm order</ConfirmButton>
        )}
        {write && o.status === "CONFIRMED" && !o.invoiceId && <Button loading={invoice.isPending} onClick={() => invoice.mutate(undefined)}><FileText />Generate invoice</Button>}
        {o.invoiceId && (
          <Button variant="outline" onClick={() => download(`/invoices/${o.invoiceId}/pdf`, `${o.invoiceNumber}.pdf`).catch((e: Error) => toast.error(e.message))}><Download />{o.invoiceNumber}.pdf</Button>
        )}
        {write && o.status !== "CANCELLED" && (
          <ConfirmButton variant="outline" destructive confirmLabel="Cancel order" title="Cancel order" description="A confirmed order's stock is returned and its invoice voided. Orders with payments cannot be cancelled." onConfirm={() => cancel.mutate(undefined)}><XCircle />Cancel</ConfirmButton>
        )}
      </PageHeader>
      <div className="grid gap-4 xl:grid-cols-3">
        <Card className="overflow-x-auto xl:col-span-2">
          <table className="w-full text-sm">
            <thead><tr className="border-b text-left text-xs uppercase tracking-wide text-muted-foreground">
              <th className="px-5 py-2.5 font-medium">Product</th><th className="px-5 py-2.5 font-medium">SKU</th>
              <th className="px-5 py-2.5 text-right font-medium">Qty</th><th className="px-5 py-2.5 text-right font-medium">Unit price</th><th className="px-5 py-2.5 text-right font-medium">Amount</th>
            </tr></thead>
            <tbody>
              {o.items.map((i, n) => (
                <tr key={n} className="border-b last:border-0">
                  <td className="px-5 py-2.5 font-medium">{i.product}</td><td className="px-5 py-2.5 font-mono text-xs">{i.sku}</td>
                  <td className="px-5 py-2.5 text-right">{i.quantity}</td><td className="px-5 py-2.5 text-right tabular-nums">{money(i.unitPrice)}</td><td className="px-5 py-2.5 text-right tabular-nums">{money(i.lineTotal)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </Card>
        <Card className="h-fit space-y-4 p-5 text-sm">
          <div className="flex items-center justify-between"><span className="text-muted-foreground">Status</span><StatusBadge value={o.status} /></div>
          <dl className="space-y-1.5 border-t pt-4 tabular-nums">
            <div className="flex justify-between"><dt className="text-muted-foreground">Subtotal</dt><dd>{money(o.subtotal)}</dd></div>
            <div className="flex justify-between"><dt className="text-muted-foreground">Discount</dt><dd>-{money(o.discount)}</dd></div>
            <div className="flex justify-between"><dt className="text-muted-foreground">Tax ({o.taxRate}%)</dt><dd>{money(o.taxAmount)}</dd></div>
            <div className="flex justify-between text-base font-semibold"><dt>Total</dt><dd>{money(o.total)}</dd></div>
          </dl>
          {o.notes && <p className="border-t pt-4 text-muted-foreground">{o.notes}</p>}
        </Card>
      </div>
    </>
  );
}
