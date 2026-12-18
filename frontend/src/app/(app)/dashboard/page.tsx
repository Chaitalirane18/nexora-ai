"use client";

import { Download } from "lucide-react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { Area, AreaChart, Bar, BarChart, CartesianGrid, Legend, ResponsiveContainer, Tooltip, XAxis, YAxis } from "recharts";
import { toast } from "sonner";
import { DateRangePicker, defaultRange } from "@/components/date-range";
import { Button, Card, EmptyState, ErrorState, PageHeader, Skeleton, StatusBadge } from "@/components/ui";
import { download, qs } from "@/lib/api";
import { useApiQuery } from "@/lib/hooks";
import { date, money } from "@/lib/utils";

type Dashboard = {
  kpis: Record<string, number>;
  trends: { month: string; sales: number; purchases: number; expenses: number }[];
  revenueByCategory: { category: string; revenue: number }[];
  recentTransactions: { id: string; direction: string; amount: number; date: string; reference: string; party: string }[];
  comparison: { currentMonth: number; previousMonthToDate: number; previousMonth: number };
  indicators: { grossMargin: number | null; netMargin: number | null; orders: number; averageOrderValue: number; collectionRate: number | null };
};

const axis = { fontSize: 12, fill: "var(--muted-foreground)" };
const tooltip = { background: "var(--card)", border: "1px solid var(--border)", borderRadius: 8, fontSize: 12 };

function monthBounds(month: string) {
  const [y, m] = month.split("-").map(Number);
  return { from: `${month}-01`, to: `${month}-${String(new Date(y, m, 0).getDate()).padStart(2, "0")}` };
}

export default function DashboardPage() {
  const router = useRouter();
  const [range, setRange] = useState(defaultRange);
  const query = useApiQuery<Dashboard>("/dashboard" + qs(range));
  const exportAs = (format: string) => download("/dashboard/export" + qs({ ...range, format }), `dashboard.${format}`).catch((e: Error) => toast.error(e.message));
  const fmt = (v: number) => money(v);

  const header = (
    <PageHeader title="Executive dashboard" description="Computed from your organization's live records.">
      <DateRangePicker value={range} onChange={setRange} />
      <Button variant="outline" size="sm" onClick={() => exportAs("csv")}><Download />CSV</Button>
      <Button variant="outline" size="sm" onClick={() => exportAs("pdf")}><Download />PDF</Button>
    </PageHeader>
  );
  if (query.isError) return <>{header}<ErrorState error={query.error} retry={() => query.refetch()} /></>;
  if (query.isPending) return <>{header}<div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">{Array.from({ length: 8 }, (_, i) => <Skeleton key={i} className="h-24" />)}</div></>;

  const { kpis, trends, revenueByCategory, recentTransactions, comparison, indicators } = query.data;
  const cards = [
    ["Total revenue", fmt(kpis.revenue), "/sales"],
    ["Total expenses", fmt(kpis.expenses), "/expenses"],
    ["Net profit", fmt(kpis.netProfit), "/reports"],
    ["Outstanding invoices", fmt(kpis.outstandingInvoices), "/invoices?outstanding=true"],
    ["Pending payments to suppliers", fmt(kpis.pendingPayments), "/purchases"],
    ["Customers", kpis.customers.toLocaleString(), "/customers"],
    ["Products", kpis.products.toLocaleString(), "/products"],
    ["Low-stock products", kpis.lowStock.toLocaleString(), "/inventory?lowStock=true"],
    ["Pending purchase orders", kpis.pendingPurchaseOrders.toLocaleString(), "/purchases"],
  ];
  const change = comparison.previousMonthToDate ? ((comparison.currentMonth - comparison.previousMonthToDate) / comparison.previousMonthToDate) * 100 : null;
  const pct = (v: number | null) => (v === null ? "—" : `${v}%`);
  const maxCategory = Math.max(1, ...revenueByCategory.map((c) => c.revenue));
  const drillSales = (state: { activeLabel?: string }) => {
    if (state?.activeLabel) router.push("/sales" + qs(monthBounds(state.activeLabel)));
  };

  return (
    <>
      {header}
      <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
        {cards.map(([title, value, href]) => (
          <Link key={title} href={href}>
            <Card className="p-4 transition-colors hover:border-primary/50">
              <p className="text-xs text-muted-foreground">{title}</p>
              <p className="mt-1 text-2xl font-semibold tabular-nums">{value}</p>
            </Card>
          </Link>
        ))}
      </div>
      <div className="mt-4 grid gap-4 xl:grid-cols-2">
        <Card className="p-5">
          <h2 className="text-sm font-semibold">Sales trend</h2>
          <p className="mb-3 text-xs text-muted-foreground">Sales and expenses by month. Click a month to open its orders.</p>
          <ResponsiveContainer width="100%" height={260}>
            <AreaChart data={trends} onClick={drillSales} style={{ cursor: "pointer" }}>
              <CartesianGrid stroke="var(--border)" vertical={false} />
              <XAxis dataKey="month" tick={axis} tickLine={false} axisLine={false} />
              <YAxis tick={axis} tickLine={false} axisLine={false} width={48} tickFormatter={(v: number) => `${Math.round(v / 1000)}k`} />
              <Tooltip contentStyle={tooltip} formatter={(v) => fmt(Number(v))} />
              <Legend wrapperStyle={{ fontSize: 12 }} />
              <Area name="Sales" dataKey="sales" stroke="var(--chart-1)" fill="var(--chart-1)" fillOpacity={0.12} strokeWidth={2} />
              <Area name="Expenses" dataKey="expenses" stroke="var(--chart-3)" fill="var(--chart-3)" fillOpacity={0.08} strokeWidth={2} />
            </AreaChart>
          </ResponsiveContainer>
        </Card>
        <Card className="p-5">
          <h2 className="text-sm font-semibold">Purchase trend</h2>
          <p className="mb-3 text-xs text-muted-foreground">Submitted purchase orders by month.</p>
          <ResponsiveContainer width="100%" height={260}>
            <BarChart data={trends}>
              <CartesianGrid stroke="var(--border)" vertical={false} />
              <XAxis dataKey="month" tick={axis} tickLine={false} axisLine={false} />
              <YAxis tick={axis} tickLine={false} axisLine={false} width={48} tickFormatter={(v: number) => `${Math.round(v / 1000)}k`} />
              <Tooltip contentStyle={tooltip} formatter={(v) => fmt(Number(v))} cursor={{ fill: "var(--muted)" }} />
              <Bar name="Purchases" dataKey="purchases" fill="var(--chart-2)" radius={[4, 4, 0, 0]} />
            </BarChart>
          </ResponsiveContainer>
        </Card>
        <Card className="p-5">
          <h2 className="mb-4 text-sm font-semibold">Revenue by category</h2>
          {revenueByCategory.length === 0 ? <EmptyState title="No sales in this period" /> : (
            <div className="space-y-3">
              {revenueByCategory.map((c) => (
                <div key={c.category}>
                  <div className="mb-1 flex justify-between text-sm"><span>{c.category}</span><span className="tabular-nums text-muted-foreground">{fmt(c.revenue)}</span></div>
                  <div className="h-2 rounded-full bg-muted"><div className="h-2 rounded-full bg-primary" style={{ width: `${(c.revenue / maxCategory) * 100}%` }} /></div>
                </div>
              ))}
            </div>
          )}
        </Card>
        <Card className="p-5">
          <h2 className="mb-4 text-sm font-semibold">Performance indicators</h2>
          <dl className="grid grid-cols-2 gap-x-6 gap-y-4 text-sm">
            {[["This month to date", fmt(comparison.currentMonth)],
              ["Same days last month", fmt(comparison.previousMonthToDate)],
              ["Change", change === null ? "—" : `${change > 0 ? "+" : ""}${change.toFixed(1)}%`],
              ["Last month, full", fmt(comparison.previousMonth)],
              ["Gross margin", pct(indicators.grossMargin)], ["Net margin", pct(indicators.netMargin)],
              ["Average order value", fmt(indicators.averageOrderValue)], ["Collection rate", pct(indicators.collectionRate)],
            ].map(([k, v]) => (
              <div key={k}><dt className="text-xs text-muted-foreground">{k}</dt><dd className="mt-0.5 text-base font-medium tabular-nums">{v}</dd></div>
            ))}
          </dl>
        </Card>
      </div>
      <Card className="mt-4">
        <div className="flex items-center justify-between border-b px-5 py-3">
          <h2 className="text-sm font-semibold">Recent transactions</h2>
          <Link className="text-xs text-primary" href="/payments">View all</Link>
        </div>
        {recentTransactions.length === 0 ? <EmptyState title="No payments in this period" /> : (
          <div className="overflow-x-auto">
            <table className="w-full text-sm">
              <tbody>
                {recentTransactions.map((t) => (
                  <tr key={t.id} className="border-b last:border-0">
                    <td className="px-5 py-2.5 text-muted-foreground">{date(t.date)}</td>
                    <td className="px-5 py-2.5">{t.party}</td>
                    <td className="px-5 py-2.5">{t.reference}</td>
                    <td className="px-5 py-2.5"><StatusBadge value={t.direction} /></td>
                    <td className="px-5 py-2.5 text-right font-medium tabular-nums">{fmt(t.amount)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </Card>
    </>
  );
}
