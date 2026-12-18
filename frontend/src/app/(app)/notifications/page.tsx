"use client";

import { CheckCheck } from "lucide-react";
import Link from "next/link";
import { useState } from "react";
import { DataTable } from "@/components/data-table";
import { Button, PageHeader } from "@/components/ui";
import { api } from "@/lib/api";
import { useApiMutation } from "@/lib/hooks";
import { date } from "@/lib/utils";

type Row = { id: string; title: string; body: string; link: string | null; read: boolean; createdAt: string };

export default function NotificationsPage() {
  const [unread, setUnread] = useState(false);
  const mark = useApiMutation((v: { id: string; read: boolean }) => api(`/notifications/${v.id}?read=${v.read}`, "PUT"));
  const all = useApiMutation(() => api("/notifications/read-all", "POST"), "All notifications marked as read");
  return (
    <>
      <PageHeader title="Notifications" description="Alerts, approvals and reminders for your account.">
        <Button variant="outline" onClick={() => all.mutate(undefined)}><CheckCheck />Mark all read</Button>
      </PageHeader>
      <DataTable<Row> path="/notifications" filters={{ unread }} empty={{ title: "No notifications" }}
        toolbar={<label className="flex items-center gap-2 text-sm"><input type="checkbox" checked={unread} onChange={(e) => setUnread(e.target.checked)} />Unread only</label>}
        columns={[
          { header: "Notification", cell: ({ row }) => (
            <div>
              {row.original.link ? <Link className="font-medium text-primary" href={row.original.link}>{row.original.title}</Link> : <span className="font-medium">{row.original.title}</span>}
              <p className="text-xs text-muted-foreground">{row.original.body}</p>
            </div>
          ) },
          { header: "Date", cell: ({ row }) => date(row.original.createdAt) },
          { id: "state", header: "", cell: ({ row }) => (
            <Button variant="ghost" size="sm" onClick={() => mark.mutate({ id: row.original.id, read: !row.original.read })}>{row.original.read ? "Mark unread" : "Mark read"}</Button>
          ) },
        ]} />
    </>
  );
}
