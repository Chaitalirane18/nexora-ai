"use client";

import { Info } from "lucide-react";
import { useState } from "react";
import { Area, AreaChart, CartesianGrid, ResponsiveContainer, Tooltip, XAxis, YAxis } from "recharts";
import { Card, EmptyState, ErrorState, PageHeader, Select, Skeleton, StatusBadge } from "@/components/ui";
import { useApiQuery } from "@/lib/hooks";
import type { Page, Product } from "@/lib/types";

type Forecast = {
  status: "ok" | "insufficient_data";
  explanation: string;
  predicted_demand?: number;
  lower?: number;
  upper?: number;
  method?: string;
  confidence?: string;
  recommendedQuantity?: number;
  recommendation?: string;
  product: { name: string; stock: number; minStock: number };
  history: { week: string; units: number }[];
};

export default function ForecastingPage() {
  const products = useApiQuery<Page<Product>>("/products?size=200&sort=name,asc");
  const [chosen, setChosen] = useState("");
  const [weeks, setWeeks] = useState(4);
  const productId = chosen || products.data?.items[0]?.id;
  const query = useApiQuery<Forecast>(`/forecast/products/${productId}?weeks=${weeks}`, !!productId);
  const f = query.data;
  return (
    <>
      <PageHeader title="Demand forecast" description="Statistical estimates of future demand, with reorder suggestions.">
        <Select className="w-64" aria-label="Product" value={productId ?? ""} onChange={(e) => setChosen(e.target.value)}>
          {products.data?.items.map((p) => <option key={p.id} value={p.id}>{p.name}</option>)}
        </Select>
        <Select className="w-auto" aria-label="Horizon" value={weeks} onChange={(e) => setWeeks(Number(e.target.value))}>
          {[2, 4, 8, 12].map((w) => <option key={w} value={w}>Next {w} weeks</option>)}
        </Select>
      </PageHeader>
      {products.data?.items.length === 0 ? <Card><EmptyState title="No products yet" description="Add products and record sales to see forecasts." /></Card>
        : query.isError ? <Card><ErrorState error={query.error} retry={() => query.refetch()} /></Card>
        : !f ? <Skeleton className="h-72" />
        : f.status === "insufficient_data" ? <Card><EmptyState title="Not enough history to forecast" description={f.explanation} /></Card>
        : (
          <>
            <div className="mb-4 flex items-center gap-2 rounded-lg bg-primary/10 px-4 py-2 text-xs text-primary"><Info className="size-4" />Predictions are estimates based on past sales. Review them before placing an order.</div>
            <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
              {[["Estimated demand", `${Math.round(f.predicted_demand!)} units`], ["Likely range", `${Math.round(f.lower!)} – ${Math.round(f.upper!)} units`],
                ["Current stock / minimum", `${f.product.stock} / ${f.product.minStock}`], ["Suggested reorder", `${f.recommendedQuantity} units`]].map(([k, v]) => (
                <Card key={k} className="p-4"><p className="text-xs text-muted-foreground">{k}</p><p className="mt-1 text-xl font-semibold tabular-nums">{v}</p></Card>
              ))}
            </div>
            <Card className="mt-4 p-5">
              <h2 className="mb-3 text-sm font-semibold">Weekly units sold</h2>
              <ResponsiveContainer width="100%" height={280}>
                <AreaChart data={f.history}>
                  <CartesianGrid stroke="var(--border)" vertical={false} />
                  <XAxis dataKey="week" tick={{ fontSize: 11, fill: "var(--muted-foreground)" }} tickLine={false} axisLine={false} minTickGap={48} />
                  <YAxis tick={{ fontSize: 11, fill: "var(--muted-foreground)" }} tickLine={false} axisLine={false} width={36} />
                  <Tooltip contentStyle={{ background: "var(--card)", border: "1px solid var(--border)", borderRadius: 8, fontSize: 12 }} />
                  <Area name="Units" dataKey="units" stroke="var(--chart-1)" fill="var(--chart-1)" fillOpacity={0.12} strokeWidth={2} />
                </AreaChart>
              </ResponsiveContainer>
            </Card>
            <Card className="mt-4 space-y-2 p-5 text-sm">
              <div className="flex items-center gap-2"><h2 className="font-semibold">How this was calculated</h2><span className="text-xs text-muted-foreground">Confidence</span><StatusBadge value={f.confidence} /></div>
              <p className="text-muted-foreground">{f.explanation}</p>
              <p>{f.recommendation}</p>
            </Card>
          </>
        )}
    </>
  );
}
