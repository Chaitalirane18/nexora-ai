"use client";

import { Plus } from "lucide-react";
import Link from "next/link";
import { useState } from "react";
import { DataTable } from "@/components/data-table";
import { Button, PageHeader, Select, StatusBadge } from "@/components/ui";
import { usePermission } from "@/lib/hooks";
import { date, label, money } from "@/lib/utils";

type Row = { id: string; number: string; status: string; orderDate: string; expectedDate: string | null; total: number; outstanding: number; supplier: string };
const statuses = ["DRAFT", "PENDING_APPROVAL", "APPROVED", "PARTIALLY_RECEIVED", "RECEIVED", "CANCELLED"];

export default function PurchasesPage() {
  const can = usePermission();
  const [status, setStatus] = useState("");
  return (
    <>
      <PageHeader title="Purchase orders" description="Order, approve and receive stock from suppliers.">
        {can("PURCHASE_WRITE") && <Button asChild><Link href="/purchases/new"><Plus />New purchase order</Link></Button>}
      </PageHeader>
      <DataTable<Row> path="/purchase-orders" filters={{ status }} searchPlaceholder="Search order or supplier"
        empty={{ title: "No purchase orders found" }}
        toolbar={
          <Select className="w-auto" aria-label="Filter by status" value={status} onChange={(e) => setStatus(e.target.value)}>
            <option value="">All statuses</option>
            {statuses.map((s) => <option key={s} value={s}>{label(s)}</option>)}
          </Select>
        }
        columns={[
          { header: "Order", cell: ({ row }) => <Link className="font-medium text-primary" href={`/purchases/${row.original.id}`}>{row.original.number}</Link> },
          { header: "Supplier", accessorKey: "supplier" },
          { header: "Date", cell: ({ row }) => date(row.original.orderDate) },
          { header: "Expected", cell: ({ row }) => date(row.original.expectedDate) },
          { header: "Status", cell: ({ row }) => <StatusBadge value={row.original.status} /> },
          { header: "Total", cell: ({ row }) => <span className="tabular-nums">{money(row.original.total)}</span> },
          { header: "Unpaid", cell: ({ row }) => <span className="tabular-nums">{money(row.original.outstanding)}</span> },
        ]} />
    </>
  );
}
