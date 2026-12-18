"use client";

import { GitBranch, Plus, Sparkles } from "lucide-react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { Button, Card, EmptyState, ErrorState, Modal, PageHeader, Skeleton, StatusBadge, Textarea } from "@/components/ui";
import { api } from "@/lib/api";
import { useApiMutation, useApiQuery, usePermission } from "@/lib/hooks";
import type { WfDefinition, Workflow } from "@/lib/types";
import { date, label } from "@/lib/utils";

type Proposal = { definition: WfDefinition; errors: string[]; provider: string; mock: boolean };

function Copilot() {
  const router = useRouter();
  const [open, setOpen] = useState(false);
  const [prompt, setPrompt] = useState("When a product stock falls below its minimum level, notify the purchase manager and create a draft purchase order.");
  const propose = useApiMutation((p: string) => api<Proposal>("/workflows/copilot", "POST", { prompt: p }));
  const save = useApiMutation((d: WfDefinition) => api<Workflow>("/workflows?ai=true", "POST", d), "Saved as a draft for review", (w) => router.push(`/workflows/${w.id}`));
  const proposal = propose.data;
  return (
    <>
      <Button variant="outline" onClick={() => setOpen(true)}><Sparkles />Describe a workflow</Button>
      <Modal open={open} onOpenChange={(o) => { setOpen(o); if (!o) propose.reset(); }} wide title="Workflow copilot"
        description="Describe the automation in plain language. You will review the proposal before anything is saved, and it cannot run until someone approves it.">
        <Textarea value={prompt} onChange={(e) => setPrompt(e.target.value)} aria-label="Workflow description" maxLength={2000} />
        <div className="mt-3 flex justify-end"><Button loading={propose.isPending} disabled={!prompt.trim()} onClick={() => propose.mutate(prompt)}>Generate proposal</Button></div>
        {proposal && (
          <div className="mt-4 space-y-3" data-testid="proposal">
            {proposal.mock && <p className="rounded-lg bg-warning/10 px-3 py-2 text-xs text-warning">Demo mode: this proposal was built from a rule-based template, not a language model.</p>}
            <ol className="space-y-2">
              {proposal.definition.nodes.map((n) => (
                <li key={n.key} className="rounded-lg border px-3 py-2 text-xs">
                  <span className="font-semibold">{label(n.type)}</span>
                  <span className="ml-2 text-muted-foreground">{Object.entries(n.config).map(([k, v]) => `${k}: ${v}`).join(" · ")}</span>
                  {proposal.definition.edges.filter((e) => e.source === n.key).map((e, i) => (
                    <span key={i} className="mt-1 block text-muted-foreground">{e.branch ? `if ${e.branch} ` : "then "}→ {e.target}</span>
                  ))}
                </li>
              ))}
            </ol>
            {proposal.errors.map((e) => <p key={e} className="text-xs text-destructive">{e}</p>)}
            <div className="flex justify-end gap-2">
              <Button variant="outline" onClick={() => propose.reset()}>Discard</Button>
              <Button loading={save.isPending} onClick={() => save.mutate(proposal.definition)}>Save as draft</Button>
            </div>
          </div>
        )}
      </Modal>
    </>
  );
}

export default function WorkflowsPage() {
  const can = usePermission();
  const query = useApiQuery<Workflow[]>("/workflows");
  return (
    <>
      <PageHeader title="Workflows" description="Automate responses to stock, order and invoice events.">
        {can("WORKFLOW_WRITE") && <>
          <Copilot />
          <Button asChild><Link href="/workflows/new"><Plus />New workflow</Link></Button>
        </>}
      </PageHeader>
      {query.isError ? <ErrorState error={query.error} retry={() => query.refetch()} />
        : query.isPending ? <Skeleton className="h-48" />
        : query.data.length === 0 ? <Card><EmptyState title="No workflows yet" description="Build one visually or describe it to the copilot." /></Card>
        : (
          <div className="grid gap-3 md:grid-cols-2 xl:grid-cols-3">
            {query.data.map((w) => (
              <Link key={w.id} href={`/workflows/${w.id}`}>
                <Card className="h-full p-4 transition-colors hover:border-primary/50">
                  <div className="flex items-start justify-between gap-2">
                    <span className="grid size-9 place-items-center rounded-lg bg-primary/10 text-primary"><GitBranch className="size-4" /></span>
                    <StatusBadge value={w.status} />
                  </div>
                  <h2 className="mt-3 text-sm font-semibold">{w.name}</h2>
                  <p className="mt-1 line-clamp-2 text-xs text-muted-foreground">{w.description}</p>
                  <p className="mt-3 text-[11px] text-muted-foreground">{w.nodes.length} steps · {w.source === "AI" ? "AI proposed" : "Built manually"} · updated {date(w.updatedAt)}</p>
                </Card>
              </Link>
            ))}
          </div>
        )}
    </>
  );
}
