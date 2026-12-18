"use client";

import { useState } from "react";
import { DataTable } from "@/components/data-table";
import { PageHeader, Select, StatusBadge } from "@/components/ui";
import { date, label, money } from "@/lib/utils";

type Row = { id: string; direction: string; amount: number; method: string; reference: string | null; paymentDate: string; documentNumber: string; party: string };

export default function PaymentsPage() {
  const [direction, setDirection] = useState("");
  return (
    <>
      <PageHeader title="Payments" description="Money received from customers and paid to suppliers. Record payments from an invoice or a purchase order." />
      <DataTable<Row> path="/payments" filters={{ direction }} empty={{ title: "No payments found" }}
        toolbar={
          <Select className="w-auto" aria-label="Filter by direction" value={direction} onChange={(e) => setDirection(e.target.value)}>
            <option value="">All transactions</option>
            <option value="INCOMING">Customer payments</option>
            <option value="OUTGOING">Supplier payments</option>
          </Select>
        }
        columns={[
          { header: "Date", cell: ({ row }) => date(row.original.paymentDate) },
          { header: "Direction", cell: ({ row }) => <StatusBadge value={row.original.direction} /> },
          { header: "Party", accessorKey: "party" },
          { header: "Document", accessorKey: "documentNumber" },
          { header: "Method", cell: ({ row }) => label(row.original.method) },
          { header: "Reference", cell: ({ row }) => row.original.reference ?? "—" },
          { header: "Amount", cell: ({ row }) => <span className="font-medium tabular-nums">{money(row.original.amount)}</span> },
        ]} />
    </>
  );
}
