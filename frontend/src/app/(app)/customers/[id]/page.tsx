"use client";

import Link from "next/link";
import { useParams } from "next/navigation";
import { Card, EmptyState, ErrorState, PageHeader, Skeleton, StatusBadge } from "@/components/ui";
import { useApiQuery } from "@/lib/hooks";
import type { Customer } from "@/lib/types";
import { date, money } from "@/lib/utils";

type Profile = {
  customer: Customer;
  outstanding: number;
  orders: { id: string; number: string; status: string; orderDate: string; total: number }[];
  invoices: { id: string; number: string; status: string; dueDate: string; total: number; outstanding: number }[];
};

export default function CustomerPage() {
  const { id } = useParams<{ id: string }>();
  const query = useApiQuery<Profile>(`/customers/${id}`);
  if (query.isError) return <ErrorState error={query.error} retry={() => query.refetch()} />;
  if (query.isPending) return <Skeleton className="h-64" />;
  const { customer: c, orders, invoices, outstanding } = query.data;
  return (
    <>
      <PageHeader title={c.name} description={c.company ?? undefined} />
      <div className="grid gap-4 lg:grid-cols-3">
        <Card className="space-y-3 p-5 text-sm">
          <h2 className="font-semibold">Contact information</h2>
          {[["Email", c.email], ["Phone", c.phone], ["Address", c.address]].map(([k, v]) => (
            <div key={k}><p className="text-xs text-muted-foreground">{k}</p><p>{v || "—"}</p></div>
          ))}
          <StatusBadge value={c.status} />
          <div className="border-t pt-3">
            <p className="text-xs text-muted-foreground">Outstanding balance</p>
            <p className="text-2xl font-semibold tabular-nums">{money(outstanding)}</p>
          </div>
        </Card>
        <div className="space-y-4 lg:col-span-2">
          <Card>
            <h2 className="border-b px-5 py-3 text-sm font-semibold">Invoices</h2>
            {invoices.length === 0 ? <EmptyState title="No invoices" /> : (
              <div className="max-h-72 overflow-auto"><table className="w-full text-sm"><tbody>
                {invoices.map((i) => (
                  <tr key={i.id} className="border-b last:border-0">
                    <td className="px-5 py-2.5 font-medium">{i.number}</td>
                    <td className="px-5 py-2.5 text-muted-foreground">Due {date(i.dueDate)}</td>
                    <td className="px-5 py-2.5"><StatusBadge value={i.status} /></td>
                    <td className="px-5 py-2.5 text-right tabular-nums">{money(i.total)}</td>
                  </tr>
                ))}
              </tbody></table></div>
            )}
          </Card>
          <Card>
            <h2 className="border-b px-5 py-3 text-sm font-semibold">Transaction history</h2>
            {orders.length === 0 ? <EmptyState title="No orders" /> : (
              <div className="max-h-72 overflow-auto"><table className="w-full text-sm"><tbody>
                {orders.map((o) => (
                  <tr key={o.id} className="border-b last:border-0">
                    <td className="px-5 py-2.5"><Link className="font-medium text-primary" href={`/sales/${o.id}`}>{o.number}</Link></td>
                    <td className="px-5 py-2.5 text-muted-foreground">{date(o.orderDate)}</td>
                    <td className="px-5 py-2.5"><StatusBadge value={o.status} /></td>
                    <td className="px-5 py-2.5 text-right tabular-nums">{money(o.total)}</td>
                  </tr>
                ))}
              </tbody></table></div>
            )}
          </Card>
        </div>
      </div>
    </>
  );
}
