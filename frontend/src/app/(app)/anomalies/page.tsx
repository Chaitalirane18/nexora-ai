"use client";

import { Info, ScanSearch } from "lucide-react";
import Link from "next/link";
import { Button, Card, EmptyState, ErrorState, PageHeader, Select, Skeleton, StatusBadge } from "@/components/ui";
import { api } from "@/lib/api";
import { useApiMutation, useApiQuery } from "@/lib/hooks";
import { date, label } from "@/lib/utils";

type Anomaly = {
  id: string; type: string; severity: string; score: number; reason: string; recommendation: string;
  related: { label: string; href: string }[]; status: string; createdAt: string;
};

export default function AnomaliesPage() {
  const query = useApiQuery<Anomaly[]>("/anomalies");
  const scan = useApiMutation(() => api<number>("/anomalies/scan", "POST"), "Scan complete");
  const update = useApiMutation((v: { id: string; status: string }) => api(`/anomalies/${v.id}`, "PUT", { status: v.status }), "Status updated");
  return (
    <>
      <PageHeader title="Anomaly detection" description="Statistical checks on sales, expenses, invoices and stock movements.">
        <Button loading={scan.isPending} onClick={() => scan.mutate(undefined)}><ScanSearch />Run scan</Button>
      </PageHeader>
      <div className="mb-4 flex items-center gap-2 rounded-lg bg-primary/10 px-4 py-2 text-xs text-primary">
        <Info className="size-4 shrink-0" />An anomaly is an unusual pattern that deserves a look. It is not evidence of fraud or error until someone has investigated it.
      </div>
      {query.isError ? <ErrorState error={query.error} retry={() => query.refetch()} />
        : query.isPending ? <Skeleton className="h-64" />
        : query.data.length === 0 ? <Card><EmptyState title="No anomalies recorded" description="Run a scan to check your recent activity." /></Card>
        : (
          <div className="space-y-3">
            {query.data.map((a) => (
              <Card key={a.id} className="p-4">
                <div className="flex flex-wrap items-center gap-2">
                  <span className="text-sm font-semibold">{label(a.type)}</span>
                  <StatusBadge value={a.severity} />
                  <span className="text-xs text-muted-foreground">Score {a.score} · detected {date(a.createdAt)}</span>
                  <Select className="ml-auto h-8 w-auto" aria-label="Status" value={a.status} onChange={(e) => update.mutate({ id: a.id, status: e.target.value })}>
                    {["OPEN", "INVESTIGATING", "DISMISSED", "RESOLVED"].map((s) => <option key={s} value={s}>{label(s)}</option>)}
                  </Select>
                </div>
                <p className="mt-2 text-sm">{a.reason}</p>
                <p className="mt-1 text-sm text-muted-foreground"><span className="font-medium">Recommended investigation: </span>{a.recommendation}</p>
                <div className="mt-2 flex flex-wrap gap-3 text-xs">
                  {a.related.map((r) => <Link key={r.label} className="text-primary" href={r.href}>Related: {r.label}</Link>)}
                </div>
              </Card>
            ))}
          </div>
        )}
    </>
  );
}
