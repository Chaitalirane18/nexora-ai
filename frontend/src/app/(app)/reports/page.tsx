"use client";

import { Download } from "lucide-react";
import { useState } from "react";
import { Bar, BarChart, CartesianGrid, ResponsiveContainer, Tooltip, XAxis, YAxis } from "recharts";
import { toast } from "sonner";
import { DateRangePicker, defaultRange } from "@/components/date-range";
import { Button, Card, EmptyState, ErrorState, Input, PageHeader, Select, Skeleton } from "@/components/ui";
import { download, qs } from "@/lib/api";
import { useApiQuery } from "@/lib/hooks";

type Report = { title: string; columns: string[]; rows: (string | number | null)[][] };

const reports = [
  { value: "sales", label: "Sales", chart: null },
  { value: "purchases", label: "Purchases", chart: null },
  { value: "inventory", label: "Inventory", chart: null },
  { value: "payments", label: "Payments", chart: null },
  { value: "customers", label: "Customer performance", chart: { x: 0, y: 2 } },
  { value: "suppliers", label: "Supplier performance", chart: { x: 0, y: 2 } },
  { value: "profitability", label: "Business profitability", chart: { x: 0, y: 4 } },
];

export default function ReportsPage() {
  const [type, setType] = useState("profitability");
  const [range, setRange] = useState(defaultRange);
  const [q, setQ] = useState("");
  const query = useApiQuery<Report>(`/reports/${type}` + qs({ ...range, q }));
  const chart = reports.find((r) => r.value === type)?.chart;
  const save = (format: string) => download(`/reports/${type}` + qs({ ...range, q, format }), `${type}-report.${format}`).catch((e: Error) => toast.error(e.message));
  return (
    <>
      <PageHeader title="Reports" description="Filter, visualise and export operational reports.">
        <Button variant="outline" size="sm" onClick={() => save("csv")}><Download />CSV</Button>
        <Button variant="outline" size="sm" onClick={() => save("pdf")}><Download />PDF</Button>
      </PageHeader>
      <Card className="mb-4 flex flex-wrap items-center gap-2 p-3">
        <Select className="h-8 w-auto" aria-label="Report type" value={type} onChange={(e) => setType(e.target.value)}>
          {reports.map((r) => <option key={r.value} value={r.value}>{r.label}</option>)}
        </Select>
        <DateRangePicker value={range} onChange={setRange} />
        <Input className="h-8 w-52" placeholder="Filter rows" aria-label="Filter rows" value={q} onChange={(e) => setQ(e.target.value)} />
      </Card>
      {query.isError ? <ErrorState error={query.error} retry={() => query.refetch()} />
        : query.isPending ? <Skeleton className="h-64" />
        : query.data.rows.length === 0 ? <Card><EmptyState title="No data for these filters" /></Card>
        : (
          <>
            {chart && (
              <Card className="mb-4 p-5">
                <ResponsiveContainer width="100%" height={260}>
                  <BarChart data={query.data.rows.slice(0, 24).map((r) => ({ name: r[chart.x], value: Number(r[chart.y]) }))}>
                    <CartesianGrid stroke="var(--border)" vertical={false} />
                    <XAxis dataKey="name" tick={{ fontSize: 11, fill: "var(--muted-foreground)" }} tickLine={false} axisLine={false} />
                    <YAxis tick={{ fontSize: 11, fill: "var(--muted-foreground)" }} tickLine={false} axisLine={false} width={56} />
                    <Tooltip contentStyle={{ background: "var(--card)", border: "1px solid var(--border)", borderRadius: 8, fontSize: 12 }} cursor={{ fill: "var(--muted)" }} />
                    <Bar name={query.data.columns[chart.y]} dataKey="value" fill="var(--chart-1)" radius={[4, 4, 0, 0]} />
                  </BarChart>
                </ResponsiveContainer>
              </Card>
            )}
            <Card className="max-h-[32rem] overflow-auto">
              <table className="w-full text-sm">
                <thead className="sticky top-0 bg-card">
                  <tr className="border-b">{query.data.columns.map((c) => <th key={c} className="whitespace-nowrap px-4 py-2.5 text-left text-xs font-medium uppercase tracking-wide text-muted-foreground">{c}</th>)}</tr>
                </thead>
                <tbody>
                  {query.data.rows.map((row, i) => (
                    <tr key={i} className="border-b last:border-0">
                      {row.map((cell, j) => <td key={j} className="whitespace-nowrap px-4 py-2 tabular-nums">{typeof cell === "number" ? cell.toLocaleString() : (cell ?? "—")}</td>)}
                    </tr>
                  ))}
                </tbody>
              </table>
            </Card>
          </>
        )}
    </>
  );
}
