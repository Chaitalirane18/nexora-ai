"use client";

import { Plus, X } from "lucide-react";
import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { Suspense, useState } from "react";
import { DataTable } from "@/components/data-table";
import { Button, PageHeader, Select, StatusBadge } from "@/components/ui";
import { usePermission } from "@/lib/hooks";
import { date, label, money } from "@/lib/utils";

type Row = { id: string; number: string; status: string; orderDate: string; total: number; customer: string; paymentStatus: string | null };

function Sales() {
  const can = usePermission();
  const router = useRouter();
  const params = useSearchParams();
  const [status, setStatus] = useState("");
  const from = params.get("from"), to = params.get("to");
  return (
    <>
      <PageHeader title="Sales orders" description="Draft, confirm and invoice customer orders.">
        {can("SALES_WRITE") && <Button asChild><Link href="/sales/new"><Plus />New sales order</Link></Button>}
      </PageHeader>
      <DataTable<Row> path="/sales-orders" filters={{ status, from, to }} searchPlaceholder="Search order or customer"
        empty={{ title: "No sales orders found" }}
        toolbar={<>
          <Select className="w-auto" aria-label="Filter by status" value={status} onChange={(e) => setStatus(e.target.value)}>
            <option value="">All statuses</option>
            {["DRAFT", "CONFIRMED", "CANCELLED"].map((s) => <option key={s} value={s}>{label(s)}</option>)}
          </Select>
          {from && to && <Button variant="outline" size="sm" onClick={() => router.replace("/sales")}>{date(from)} – {date(to)}<X /></Button>}
        </>}
        columns={[
          { header: "Order", cell: ({ row }) => <Link className="font-medium text-primary" href={`/sales/${row.original.id}`}>{row.original.number}</Link> },
          { header: "Customer", accessorKey: "customer" },
          { header: "Date", cell: ({ row }) => date(row.original.orderDate) },
          { header: "Status", cell: ({ row }) => <StatusBadge value={row.original.status} /> },
          { header: "Payment", cell: ({ row }) => <StatusBadge value={row.original.paymentStatus} /> },
          { header: "Total", cell: ({ row }) => <span className="tabular-nums">{money(row.original.total)}</span> },
        ]} />
    </>
  );
}

export default function SalesPage() {
  return <Suspense><Sales /></Suspense>;
}
