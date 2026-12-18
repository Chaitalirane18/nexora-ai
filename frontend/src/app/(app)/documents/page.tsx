"use client";

import { FileSearch, Upload } from "lucide-react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useRef, useState } from "react";
import { DataTable } from "@/components/data-table";
import { Button, Card, Input, Modal, PageHeader, Select, StatusBadge } from "@/components/ui";
import { upload } from "@/lib/api";
import { useApiMutation, useApiQuery, usePermission } from "@/lib/hooks";
import { date, label } from "@/lib/utils";

type Row = { id: string; filename: string; status: string; docType: string; sizeBytes: number; duplicateOf: string | null; createdAt: string };
type Hit = { documentId: string; filename: string; content: string; score: number };

function SemanticSearch() {
  const [open, setOpen] = useState(false);
  const [input, setInput] = useState("");
  const [q, setQ] = useState("");
  const hits = useApiQuery<Hit[]>(`/documents/search?q=${encodeURIComponent(q)}`, !!q);
  return (
    <>
      <Button variant="outline" onClick={() => setOpen(true)}><FileSearch />Search passages</Button>
      <Modal open={open} onOpenChange={setOpen} wide title="Search inside documents" description="Finds the passages closest to your query using vector similarity.">
        <form className="flex gap-2" onSubmit={(e) => { e.preventDefault(); setQ(input.trim()); }}>
          <Input placeholder="e.g. payment terms" value={input} onChange={(e) => setInput(e.target.value)} />
          <Button type="submit" loading={hits.isFetching}>Search</Button>
        </form>
        <div className="mt-4 space-y-3">
          {hits.data?.length === 0 && <p className="text-sm text-muted-foreground">No passages found.</p>}
          {hits.data?.map((h, i) => (
            <Card key={i} className="p-3 text-xs">
              <Link className="font-medium text-primary" href={`/documents/${h.documentId}`}>{h.filename}</Link>
              <p className="mt-1 whitespace-pre-wrap text-muted-foreground">{h.content}</p>
            </Card>
          ))}
        </div>
      </Modal>
    </>
  );
}

export default function DocumentsPage() {
  const can = usePermission();
  const router = useRouter();
  const fileInput = useRef<HTMLInputElement>(null);
  const [docType, setDocType] = useState("INVOICE");
  const send = useApiMutation((file: File) => {
    const form = new FormData();
    form.append("file", file);
    form.append("docType", docType);
    return upload<string>("/documents", form);
  }, "Document processed", (id) => router.push(`/documents/${id}`));
  return (
    <>
      <PageHeader title="Documents" description="Upload invoices, purchase orders and business files. PDF, PNG, JPG, CSV or TXT, up to 10 MB.">
        <SemanticSearch />
        {can("DOCUMENT_WRITE") && (
          <>
            <Select className="w-auto" aria-label="Document type" value={docType} onChange={(e) => setDocType(e.target.value)}>
              {["INVOICE", "PURCHASE_ORDER", "BUSINESS_DOCUMENT", "CSV"].map((t) => <option key={t} value={t}>{label(t)}</option>)}
            </Select>
            <input ref={fileInput} type="file" hidden data-testid="file-input" accept=".pdf,.png,.jpg,.jpeg,.csv,.txt"
              onChange={(e) => { const f = e.target.files?.[0]; if (f) send.mutate(f); e.target.value = ""; }} />
            <Button loading={send.isPending} onClick={() => fileInput.current?.click()}><Upload />Upload document</Button>
          </>
        )}
      </PageHeader>
      <DataTable<Row> path="/documents" searchPlaceholder="Search file names and text"
        empty={{ title: "No documents yet", description: "Uploaded files appear here with their extracted data." }}
        columns={[
          { header: "File", cell: ({ row }) => <Link className="font-medium text-primary" href={`/documents/${row.original.id}`}>{row.original.filename}</Link> },
          { header: "Type", cell: ({ row }) => label(row.original.docType) },
          { header: "Status", cell: ({ row }) => <StatusBadge value={row.original.status} /> },
          { header: "Size", cell: ({ row }) => `${Math.max(1, Math.round(row.original.sizeBytes / 1024))} KB` },
          { header: "Duplicate", cell: ({ row }) => row.original.duplicateOf ? <Link className="text-destructive" href={`/documents/${row.original.duplicateOf}`}>Possible duplicate</Link> : "—" },
          { header: "Uploaded", cell: ({ row }) => date(row.original.createdAt) },
        ]} />
    </>
  );
}
