"use client";

import Link from "next/link";
import { useParams } from "next/navigation";
import { Card, EmptyState, ErrorState, PageHeader, Skeleton, StatusBadge } from "@/components/ui";
import { useApiQuery } from "@/lib/hooks";
import type { Supplier } from "@/lib/types";
import { date, money } from "@/lib/utils";

type Profile = {
  supplier: Supplier;
  orders: { id: string; number: string; status: string; orderDate: string; total: number }[];
  performance: { totalOrders?: number; totalValue?: number; pendingOrders?: number; completedOrders?: number; onTimeRate?: number | null };
};

export default function SupplierPage() {
  const { id } = useParams<{ id: string }>();
  const query = useApiQuery<Profile>(`/suppliers/${id}`);
  if (query.isError) return <ErrorState error={query.error} retry={() => query.refetch()} />;
  if (query.isPending) return <Skeleton className="h-64" />;
  const { supplier: s, orders, performance: p } = query.data;
  const metrics = [
    ["Total orders", p.totalOrders ?? 0], ["Purchase value", money(p.totalValue)], ["Pending orders", p.pendingOrders ?? 0],
    ["Completed orders", p.completedOrders ?? 0], ["On-time delivery", p.onTimeRate == null ? "—" : `${p.onTimeRate}%`],
  ];
  return (
    <>
      <PageHeader title={s.name} description={s.contactPerson ?? undefined} />
      <div className="mb-4 grid gap-4 sm:grid-cols-3 xl:grid-cols-5">
        {metrics.map(([k, v]) => (
          <Card key={k} className="p-4"><p className="text-xs text-muted-foreground">{k}</p><p className="mt-1 text-xl font-semibold tabular-nums">{v}</p></Card>
        ))}
      </div>
      <div className="grid gap-4 lg:grid-cols-3">
        <Card className="space-y-3 p-5 text-sm">
          <h2 className="font-semibold">Contact information</h2>
          {[["Email", s.email], ["Phone", s.phone], ["Address", s.address]].map(([k, v]) => (
            <div key={k}><p className="text-xs text-muted-foreground">{k}</p><p>{v || "—"}</p></div>
          ))}
          <StatusBadge value={s.status} />
        </Card>
        <Card className="lg:col-span-2">
          <h2 className="border-b px-5 py-3 text-sm font-semibold">Purchase history</h2>
          {orders.length === 0 ? <EmptyState title="No purchase orders" /> : (
            <div className="max-h-96 overflow-auto"><table className="w-full text-sm"><tbody>
              {orders.map((o) => (
                <tr key={o.id} className="border-b last:border-0">
                  <td className="px-5 py-2.5"><Link className="font-medium text-primary" href={`/purchases/${o.id}`}>{o.number}</Link></td>
                  <td className="px-5 py-2.5 text-muted-foreground">{date(o.orderDate)}</td>
                  <td className="px-5 py-2.5"><StatusBadge value={o.status} /></td>
                  <td className="px-5 py-2.5 text-right tabular-nums">{money(o.total)}</td>
                </tr>
              ))}
            </tbody></table></div>
          )}
        </Card>
      </div>
    </>
  );
}
