"use client";

import { Check, CreditCard, PackageCheck, Send, XCircle } from "lucide-react";
import { useParams } from "next/navigation";
import { z } from "zod";
import { FormDialog } from "@/components/form-dialog";
import { Button, Card, ConfirmButton, ErrorState, PageHeader, Skeleton, StatusBadge } from "@/components/ui";
import { paymentMethods, paymentSchema } from "@/features/schemas";
import { api } from "@/lib/api";
import { useApiMutation, useApiQuery, usePermission } from "@/lib/hooks";
import type { PurchaseOrder } from "@/lib/types";
import { date, money, today } from "@/lib/utils";

export default function PurchaseOrderPage() {
  const { id } = useParams<{ id: string }>();
  const can = usePermission();
  const query = useApiQuery<PurchaseOrder>(`/purchase-orders/${id}`);
  const act = useApiMutation((action: string) => api(`/purchase-orders/${id}/${action}`, "POST"), "Purchase order updated");
  if (query.isError) return <ErrorState error={query.error} retry={() => query.refetch()} />;
  if (query.isPending) return <Skeleton className="h-64" />;
  const o = query.data;
  const write = can("PURCHASE_WRITE");
  const receivable = o.items.filter((i) => i.receivedQuantity < i.quantity);
  const receiptSchema = z.object(Object.fromEntries(receivable.map((i) => [i.id, z.coerce.number().int("Whole units only").min(0).max(i.quantity - i.receivedQuantity, `At most ${i.quantity - i.receivedQuantity}`)])))
    .refine((v) => Object.values(v).some((n) => n > 0), { path: [receivable[0]?.id ?? ""], message: "Enter at least one received quantity" });
  const outstanding = o.total - o.paidAmount;
  return (
    <>
      <PageHeader title={o.number} description={`${o.supplier} · ${date(o.orderDate)} · ${o.warehouse}`}>
        {write && o.status === "DRAFT" && <Button onClick={() => act.mutate("submit")}><Send />Submit for approval</Button>}
        {can("PURCHASE_APPROVE") && o.status === "PENDING_APPROVAL" && <Button onClick={() => act.mutate("approve")}><Check />Approve</Button>}
        {write && (o.status === "APPROVED" || o.status === "PARTIALLY_RECEIVED") && (
          <FormDialog title="Receive goods" description="Enter the quantities delivered. Stock is updated immediately." schema={receiptSchema} successMessage="Goods received" submitLabel="Receive"
            fields={receivable.map((i) => ({ name: i.id, label: `${i.product} (${i.quantity - i.receivedQuantity} outstanding)`, type: "number" as const }))}
            defaults={Object.fromEntries(receivable.map((i) => [i.id, i.quantity - i.receivedQuantity]))}
            onSubmit={(v) => api(`/purchase-orders/${id}/receipts`, "POST", { receivedDate: today(), items: Object.entries(v).filter(([, n]) => n > 0).map(([itemId, quantity]) => ({ itemId, quantity })) })}
            trigger={(open) => <Button onClick={open}><PackageCheck />Receive goods</Button>} />
        )}
        {can("PAYMENT_WRITE") && ["APPROVED", "PARTIALLY_RECEIVED", "RECEIVED"].includes(o.status) && outstanding > 0 && (
          <FormDialog title="Record supplier payment" description={`Outstanding balance: ${money(outstanding)}`} schema={paymentSchema} successMessage="Payment recorded" submitLabel="Record payment"
            fields={[{ name: "amount", label: "Amount", type: "number" }, { name: "method", label: "Method", type: "select", options: paymentMethods }, { name: "paymentDate", label: "Payment date", type: "date" }, { name: "reference", label: "Reference" }]}
            defaults={{ amount: outstanding, method: "BANK_TRANSFER", paymentDate: today(), reference: "", notes: "" }}
            onSubmit={(v) => api("/payments", "POST", { ...v, purchaseOrderId: id })}
            trigger={(open) => <Button variant="outline" onClick={open}><CreditCard />Record payment</Button>} />
        )}
        {write && ["DRAFT", "PENDING_APPROVAL", "APPROVED"].includes(o.status) && (
          <ConfirmButton variant="outline" destructive confirmLabel="Cancel order" title="Cancel purchase order" description="This cannot be undone." onConfirm={() => act.mutate("cancel")}><XCircle />Cancel</ConfirmButton>
        )}
      </PageHeader>
      <div className="grid gap-4 xl:grid-cols-3">
        <Card className="overflow-x-auto xl:col-span-2">
          <table className="w-full text-sm">
            <thead><tr className="border-b text-left text-xs uppercase tracking-wide text-muted-foreground">
              <th className="px-5 py-2.5 font-medium">Product</th><th className="px-5 py-2.5 text-right font-medium">Ordered</th><th className="px-5 py-2.5 text-right font-medium">Received</th>
              <th className="px-5 py-2.5 text-right font-medium">Unit cost</th><th className="px-5 py-2.5 text-right font-medium">Amount</th>
            </tr></thead>
            <tbody>
              {o.items.map((i) => (
                <tr key={i.id} className="border-b last:border-0">
                  <td className="px-5 py-2.5"><span className="font-medium">{i.product}</span><span className="ml-2 font-mono text-xs text-muted-foreground">{i.sku}</span></td>
                  <td className="px-5 py-2.5 text-right">{i.quantity}</td><td className="px-5 py-2.5 text-right">{i.receivedQuantity}</td>
                  <td className="px-5 py-2.5 text-right tabular-nums">{money(i.unitCost)}</td><td className="px-5 py-2.5 text-right tabular-nums">{money(i.lineTotal)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </Card>
        <Card className="h-fit space-y-4 p-5 text-sm">
          <div className="flex items-center justify-between"><span className="text-muted-foreground">Status</span><StatusBadge value={o.status} /></div>
          <div className="flex justify-between"><span className="text-muted-foreground">Expected delivery</span><span>{date(o.expectedDate)}</span></div>
          <dl className="space-y-1.5 border-t pt-4 tabular-nums">
            <div className="flex justify-between"><dt className="text-muted-foreground">Subtotal</dt><dd>{money(o.subtotal)}</dd></div>
            <div className="flex justify-between"><dt className="text-muted-foreground">Tax ({o.taxRate}%)</dt><dd>{money(o.taxAmount)}</dd></div>
            <div className="flex justify-between text-base font-semibold"><dt>Total</dt><dd>{money(o.total)}</dd></div>
            <div className="flex justify-between"><dt className="text-muted-foreground">Paid</dt><dd>{money(o.paidAmount)}</dd></div>
            <div className="flex justify-between"><dt className="text-muted-foreground">Outstanding</dt><dd>{money(outstanding)}</dd></div>
          </dl>
          {o.notes && <p className="border-t pt-4 text-muted-foreground">{o.notes}</p>}
        </Card>
      </div>
    </>
  );
}
