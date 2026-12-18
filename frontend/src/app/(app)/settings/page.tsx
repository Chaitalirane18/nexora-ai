"use client";

import { Copy, KeyRound, Pencil, Plus, Trash2, UserPlus } from "lucide-react";
import { useState } from "react";
import { toast } from "sonner";
import { FormDialog } from "@/components/form-dialog";
import { Button, Card, ConfirmButton, EmptyState, Modal, PageHeader, StatusBadge } from "@/components/ui";
import { inviteSchema, memberSchema, namedSchema, organizationSchema, passwordSchema, profileSchema, roles } from "@/features/schemas";
import { api } from "@/lib/api";
import { useApiMutation, useApiQuery, useMe, usePermission } from "@/lib/hooks";
import type { Me } from "@/lib/types";
import { date, label } from "@/lib/utils";
import { useQueryClient } from "@tanstack/react-query";

type Member = { id: string; fullName: string; email: string; role: string; departmentId: string | null; department: string | null; jobTitle: string | null; active: boolean };
type Department = { id: string; name: string; members: number };
type Invitation = { id: string; email: string; role: string; expiresAt: string; link: string | null };
type Audit = { id: string; user: string | null; action: string; details: string | null; createdAt: string };

function Profile({ me }: { me: Me }) {
  const client = useQueryClient();
  return (
    <Card className="max-w-lg space-y-4 p-5 text-sm">
      {[["Name", me.fullName], ["Email", me.email], ["Phone", me.phone || "—"], ["Role", label(me.role)]].map(([k, v]) => (
        <div key={k}><p className="text-xs text-muted-foreground">{k}</p><p className="font-medium">{v}</p></div>
      ))}
      <div className="flex gap-2">
        <FormDialog title="Edit profile" schema={profileSchema} successMessage="Profile updated" defaults={{ fullName: me.fullName, phone: me.phone ?? "" }}
          fields={[{ name: "fullName", label: "Name" }, { name: "phone", label: "Phone" }]}
          onSubmit={async (v) => { await api("/auth/profile", "PUT", v); client.invalidateQueries({ queryKey: ["me"] }); }}
          trigger={(o) => <Button variant="outline" size="sm" onClick={o}><Pencil />Edit profile</Button>} />
        <FormDialog title="Change password" description="You will need to sign in again on your other devices." schema={passwordSchema} successMessage="Password changed"
          defaults={{ currentPassword: "", newPassword: "" }}
          fields={[{ name: "currentPassword", label: "Current password", type: "password" }, { name: "newPassword", label: "New password", type: "password" }]}
          onSubmit={(v) => api("/auth/change-password", "POST", v)}
          trigger={(o) => <Button variant="outline" size="sm" onClick={o}><KeyRound />Change password</Button>} />
      </div>
    </Card>
  );
}

function Organization({ me }: { me: Me }) {
  const client = useQueryClient();
  const org = me.organizations.find((o) => o.id === me.organizationId)!;
  return (
    <Card className="max-w-lg space-y-4 p-5 text-sm">
      {[["Organization", org.name], ["Currency", org.currency]].map(([k, v]) => (
        <div key={k}><p className="text-xs text-muted-foreground">{k}</p><p className="font-medium">{v}</p></div>
      ))}
      {me.permissions.includes("ORG_MANAGE") && (
        <FormDialog title="Edit organization" schema={organizationSchema} successMessage="Organization updated" defaults={{ name: org.name, currency: org.currency }}
          fields={[{ name: "name", label: "Name" }, { name: "currency", label: "Currency code" }]}
          onSubmit={async (v) => { await api("/organization", "PUT", v); client.invalidateQueries({ queryKey: ["me"] }); }}
          trigger={(o) => <Button variant="outline" size="sm" onClick={o}><Pencil />Edit organization</Button>} />
      )}
    </Card>
  );
}

function Team() {
  const can = usePermission();
  const manage = can("MEMBER_MANAGE");
  const members = useApiQuery<Member[]>("/members");
  const departments = useApiQuery<Department[]>("/departments").data ?? [];
  const invitations = useApiQuery<Invitation[]>("/invitations", manage);
  const revoke = useApiMutation((id: string) => api(`/invitations/${id}`, "DELETE"), "Invitation revoked");
  const [link, setLink] = useState<string | null>(null);
  return (
    <div className="space-y-4">
      <Card>
        <div className="flex items-center justify-between border-b px-5 py-3">
          <h2 className="text-sm font-semibold">Employees</h2>
          {manage && (
            <FormDialog title="Invite a team member" schema={inviteSchema} successMessage="Invitation created" submitLabel="Create invitation" defaults={{ email: "", role: "EMPLOYEE" }}
              fields={[{ name: "email", label: "Email", type: "email" }, { name: "role", label: "Role", type: "select", options: roles }]}
              onSubmit={async (v) => setLink((await api<Invitation>("/invitations", "POST", v)).link)}
              trigger={(o) => <Button size="sm" onClick={o}><UserPlus />Invite</Button>} />
          )}
        </div>
        <div className="overflow-x-auto">
          <table className="w-full text-sm"><tbody>
            {members.data?.map((m) => (
              <tr key={m.id} className="border-b last:border-0">
                <td className="px-5 py-2.5"><span className="block font-medium">{m.fullName}</span><span className="text-xs text-muted-foreground">{m.email}</span></td>
                <td className="px-5 py-2.5">{label(m.role)}</td>
                <td className="px-5 py-2.5 text-muted-foreground">{[m.jobTitle, m.department].filter(Boolean).join(" · ") || "—"}</td>
                <td className="px-5 py-2.5"><StatusBadge value={m.active ? "ACTIVE" : "INACTIVE"} /></td>
                <td className="px-5 py-2.5 text-right">
                  {manage && (
                    <FormDialog title={`Edit ${m.fullName}`} schema={memberSchema} successMessage="Member updated"
                      defaults={{ role: m.role, departmentId: m.departmentId ?? "", jobTitle: m.jobTitle ?? "", active: String(m.active) }}
                      fields={[{ name: "role", label: "Role", type: "select", options: roles },
                        { name: "departmentId", label: "Department", type: "select", options: [{ value: "", label: "None" }, ...departments.map((d) => ({ value: d.id, label: d.name }))] },
                        { name: "jobTitle", label: "Job title" },
                        { name: "active", label: "Access", type: "select", options: [{ value: "true", label: "Active" }, { value: "false", label: "Deactivated" }] }]}
                      onSubmit={(v) => api(`/members/${m.id}`, "PUT", v)}
                      trigger={(o) => <Button variant="ghost" size="icon" aria-label={`Edit ${m.fullName}`} onClick={o}><Pencil /></Button>} />
                  )}
                </td>
              </tr>
            ))}
          </tbody></table>
        </div>
      </Card>
      {manage && !!invitations.data?.length && (
        <Card>
          <h2 className="border-b px-5 py-3 text-sm font-semibold">Pending invitations</h2>
          <ul className="divide-y">
            {invitations.data.map((i) => (
              <li key={i.id} className="flex items-center gap-3 px-5 py-2.5 text-sm">
                <span className="flex-1">{i.email}<span className="ml-2 text-xs text-muted-foreground">{label(i.role)} · expires {date(i.expiresAt)}</span></span>
                <ConfirmButton variant="ghost" size="icon" aria-label={`Revoke invitation for ${i.email}`} destructive confirmLabel="Revoke" title="Revoke invitation" description="The invitation link will stop working." onConfirm={() => revoke.mutate(i.id)}><Trash2 /></ConfirmButton>
              </li>
            ))}
          </ul>
        </Card>
      )}
      <Modal open={!!link} onOpenChange={() => setLink(null)} title="Invitation link" description="Share this link with the person you invited. It is shown once and expires in 7 days.">
        <p className="break-all rounded-lg bg-muted p-3 font-mono text-xs">{link}</p>
        <div className="mt-4 flex justify-end"><Button onClick={() => { navigator.clipboard.writeText(link!); toast.success("Link copied"); }}><Copy />Copy link</Button></div>
      </Modal>
    </div>
  );
}

function Departments() {
  const can = usePermission();
  const manage = can("MEMBER_MANAGE");
  const query = useApiQuery<Department[]>("/departments");
  const remove = useApiMutation((id: string) => api(`/departments/${id}`, "DELETE"), "Department deleted");
  const fields = [{ name: "name", label: "Name" }];
  return (
    <Card className="max-w-2xl">
      <div className="flex items-center justify-between border-b px-5 py-3">
        <h2 className="text-sm font-semibold">Departments</h2>
        {manage && <FormDialog title="Add department" schema={namedSchema} fields={fields} defaults={{ name: "" }} successMessage="Department created"
          onSubmit={(v) => api("/departments", "POST", v)} trigger={(o) => <Button size="sm" onClick={o}><Plus />Add department</Button>} />}
      </div>
      {query.data?.length === 0 ? <EmptyState title="No departments yet" /> : (
        <ul className="divide-y">
          {query.data?.map((d) => (
            <li key={d.id} className="flex items-center gap-2 px-5 py-2 text-sm">
              <span className="flex-1">{d.name}<span className="ml-2 text-xs text-muted-foreground">{d.members} {d.members === 1 ? "member" : "members"}</span></span>
              {manage && <>
                <FormDialog title="Rename department" schema={namedSchema} fields={fields} defaults={{ name: d.name }} successMessage="Department updated"
                  onSubmit={(v) => api(`/departments/${d.id}`, "PUT", v)} trigger={(o) => <Button variant="ghost" size="icon" aria-label={`Rename ${d.name}`} onClick={o}><Pencil /></Button>} />
                <ConfirmButton variant="ghost" size="icon" aria-label={`Delete ${d.name}`} destructive confirmLabel="Delete" title="Delete department" description="A department can only be deleted when no members are assigned to it." onConfirm={() => remove.mutate(d.id)}><Trash2 /></ConfirmButton>
              </>}
            </li>
          ))}
        </ul>
      )}
    </Card>
  );
}

function AuditLog() {
  const query = useApiQuery<Audit[]>("/audit-logs");
  return (
    <Card className="overflow-x-auto">
      {!query.data?.length ? <EmptyState title="No audit events" /> : (
        <table className="w-full text-sm">
          <thead><tr className="border-b text-left text-xs uppercase tracking-wide text-muted-foreground"><th className="px-5 py-2.5 font-medium">When</th><th className="px-5 py-2.5 font-medium">Who</th><th className="px-5 py-2.5 font-medium">Action</th><th className="px-5 py-2.5 font-medium">Details</th></tr></thead>
          <tbody>
            {query.data.map((a) => (
              <tr key={a.id} className="border-b last:border-0">
                <td className="whitespace-nowrap px-5 py-2">{new Date(a.createdAt).toLocaleString()}</td>
                <td className="px-5 py-2">{a.user ?? "System"}</td>
                <td className="px-5 py-2">{label(a.action)}</td>
                <td className="px-5 py-2 text-muted-foreground">{a.details ?? "—"}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </Card>
  );
}

export default function SettingsPage() {
  const me = useMe().data;
  const [tab, setTab] = useState("Profile");
  if (!me) return null;
  const tabs = ["Profile", "Organization",
    ...(me.permissions.includes("MEMBER_READ") ? ["Team", "Departments"] : []),
    ...(me.permissions.includes("AUDIT_READ") ? ["Audit log"] : [])];
  return (
    <>
      <PageHeader title="Settings" description="Your account, organization and team." />
      <div className="mb-4 flex flex-wrap gap-1">
        {tabs.map((t) => <Button key={t} size="sm" variant={t === tab ? "default" : "ghost"} onClick={() => setTab(t)}>{t}</Button>)}
      </div>
      {tab === "Profile" && <Profile me={me} />}
      {tab === "Organization" && <Organization me={me} />}
      {tab === "Team" && <Team />}
      {tab === "Departments" && <Departments />}
      {tab === "Audit log" && <AuditLog />}
    </>
  );
}
