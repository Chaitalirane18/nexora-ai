"use client";

import {
  addEdge, Background, Controls, Handle, Position, ReactFlow, ReactFlowProvider, useEdgesState, useNodesState, useReactFlow,
  type Connection, type Edge, type Node, type NodeProps,
} from "@xyflow/react";
import "@xyflow/react/dist/style.css";
import { Bell, Bot, CheckCircle2, CircleStop, Clock, GitFork, Play, Power, Save, Trash2, Wrench, Zap } from "lucide-react";
import { useParams, useRouter } from "next/navigation";
import { useTheme } from "next-themes";
import { useState } from "react";
import { toast } from "sonner";
import { Button, Card, ConfirmButton, ErrorState, Field, Input, PageHeader, Select, Skeleton, StatusBadge, Textarea } from "@/components/ui";
import { api } from "@/lib/api";
import { useApiMutation, useApiQuery, usePermission } from "@/lib/hooks";
import type { Execution, WfDefinition, Workflow } from "@/lib/types";
import { cn, date, label } from "@/lib/utils";

type Data = { kind: string; config: Record<string, unknown> };
type FlowNode = Node<Data>;

const kinds = {
  TRIGGER: { icon: Zap, defaults: { event: "STOCK_CHANGED" } },
  CONDITION: { icon: GitFork, defaults: { field: "belowMinimum", operator: "eq", value: "true" } },
  ACTION: { icon: Wrench, defaults: { action: "CREATE_DRAFT_PURCHASE_ORDER" } },
  NOTIFICATION: { icon: Bell, defaults: { role: "MANAGER", message: "{{productName}} needs attention" } },
  APPROVAL: { icon: CheckCircle2, defaults: { message: "Please review this step" } },
  DELAY: { icon: Clock, defaults: { minutes: 60 } },
  AI_ANALYSIS: { icon: Bot, defaults: { prompt: "Summarise the business impact of this event" } },
  END: { icon: CircleStop, defaults: {} },
} as const;
type Kind = keyof typeof kinds;

function StepNode({ data, selected }: NodeProps<FlowNode>) {
  const Icon = kinds[data.kind as Kind]?.icon ?? Zap;
  const c = data.config;
  const detail = data.kind === "CONDITION" ? `${c.field} ${c.operator} ${c.value}` : Object.values(c).join(" ");
  return (
    <div className={cn("w-56 rounded-xl border bg-card px-3 py-2 text-xs shadow-xs", selected && "border-primary ring-2 ring-primary/25")}>
      {data.kind !== "TRIGGER" && <Handle type="target" position={Position.Top} />}
      <div className="flex items-center gap-2">
        <span className="grid size-7 shrink-0 place-items-center rounded-lg bg-primary/10 text-primary"><Icon className="size-4" /></span>
        <span className="min-w-0"><span className="block font-semibold">{label(data.kind)}</span><span className="block truncate text-muted-foreground">{detail}</span></span>
      </div>
      {data.kind === "CONDITION" ? <>
        <Handle type="source" id="true" position={Position.Bottom} style={{ left: "25%", background: "var(--success)" }} title="True" />
        <Handle type="source" id="false" position={Position.Bottom} style={{ left: "75%", background: "var(--destructive)" }} title="False" />
        <div className="mt-1 flex justify-between px-4 text-[10px] text-muted-foreground"><span>true</span><span>false</span></div>
      </> : data.kind !== "END" && <Handle type="source" position={Position.Bottom} />}
    </div>
  );
}
const nodeTypes = { step: StepNode };

const options: Record<string, string[]> = {
  event: ["STOCK_CHANGED", "SALES_ORDER_CONFIRMED", "PURCHASE_ORDER_SUBMITTED", "INVOICE_CREATED", "MANUAL"],
  operator: ["eq", "neq", "gt", "gte", "lt", "lte"],
  action: ["CREATE_DRAFT_PURCHASE_ORDER"],
  role: ["ORGANIZATION_ADMIN", "MANAGER", "EMPLOYEE"],
};

function Builder({ workflow }: { workflow: Workflow | null }) {
  const router = useRouter();
  const can = usePermission();
  const { resolvedTheme } = useTheme();
  const { screenToFlowPosition } = useReactFlow();
  const initial: WfDefinition = workflow ?? { name: "", description: "", nodes: [{ key: "trigger", type: "TRIGGER", config: { ...kinds.TRIGGER.defaults }, x: 250, y: 0 }], edges: [] };
  const [name, setName] = useState(initial.name);
  const [description, setDescription] = useState(initial.description ?? "");
  const [dirty, setDirty] = useState(!workflow);
  const [nodes, setNodes, onNodesChange] = useNodesState<FlowNode>(initial.nodes.map((n) => ({ id: n.key, type: "step", position: { x: n.x, y: n.y }, data: { kind: n.type, config: n.config } })));
  const [edges, setEdges, onEdgesChange] = useEdgesState<Edge>(initial.edges.map((e, i) => ({ id: `e${i}`, source: e.source, target: e.target, sourceHandle: e.branch, label: e.branch ?? undefined })));
  const selected = nodes.find((n) => n.selected);

  const definition = (): WfDefinition => ({
    name, description: description || null,
    nodes: nodes.map((n) => ({ key: n.id, type: n.data.kind, config: n.data.config, x: n.position.x, y: n.position.y })),
    edges: edges.map((e) => ({ source: e.source, target: e.target, branch: e.sourceHandle ?? null })),
  });
  const add = (kind: Kind, position: { x: number; y: number }) => {
    setNodes((all) => [...all.map((n) => ({ ...n, selected: false })), { id: `${kind.toLowerCase()}_${crypto.randomUUID().slice(0, 8)}`, type: "step", position, selected: true, data: { kind, config: { ...kinds[kind].defaults } } }]);
    setDirty(true);
  };
  const connect = (c: Connection) => {
    setEdges((all) => addEdge({ ...c, label: c.sourceHandle ?? undefined }, all));
    setDirty(true);
  };
  const setConfig = (key: string, value: unknown) => {
    setNodes((all) => all.map((n) => (n.id === selected?.id ? { ...n, data: { ...n.data, config: { ...n.data.config, [key]: value } } } : n)));
    setDirty(true);
  };

  const save = useApiMutation(() => api<Workflow>(workflow ? `/workflows/${workflow.id}` : "/workflows", workflow ? "PUT" : "POST", definition()), "Workflow saved", (w) => {
    setDirty(false);
    if (!workflow) router.replace(`/workflows/${w.id}`);
  });
  const validate = async () => {
    try {
      const errors = await api<string[]>("/workflows/validate", "POST", { ...definition(), name: name || "Untitled" });
      if (errors.length) toast.error("Workflow is not valid", { description: errors.join(" · ") });
      else toast.success("Workflow is valid");
    } catch (e) {
      toast.error((e as Error).message);
    }
  };
  const activate = useApiMutation(() => api(`/workflows/${workflow!.id}/activate`, "POST"), "Workflow approved and activated");
  const deactivate = useApiMutation(() => api(`/workflows/${workflow!.id}/deactivate`, "POST"), "Workflow deactivated");
  const run = useApiMutation(() => api(`/workflows/${workflow!.id}/run`, "POST", {}), "Run queued");
  const remove = useApiMutation(() => api(`/workflows/${workflow!.id}`, "DELETE"), "Workflow deleted", () => router.replace("/workflows"));
  const write = can("WORKFLOW_WRITE");

  return (
    <>
      <PageHeader title={workflow ? workflow.name : "New workflow"} description={workflow ? (workflow.source === "AI" ? "Proposed by the copilot. Review it before approving." : undefined) : "Drag steps onto the canvas and connect them."}>
        {workflow && <span className="self-center"><StatusBadge value={workflow.status} /></span>}
        <Button variant="outline" onClick={validate}>Validate</Button>
        {write && <Button loading={save.isPending} disabled={!name.trim()} onClick={() => save.mutate(undefined)}><Save />Save</Button>}
        {workflow && can("WORKFLOW_APPROVE") && workflow.status !== "ACTIVE" && (
          <ConfirmButton disabled={dirty} title="Approve and activate" description="Once active, this workflow runs automatically on your behalf whenever its trigger fires. Check each step before continuing." confirmLabel="Approve and activate" onConfirm={() => activate.mutate(undefined)}><Power />Approve and activate</ConfirmButton>
        )}
        {workflow?.status === "ACTIVE" && <>
          {write && <Button variant="outline" disabled={dirty} onClick={() => run.mutate(undefined)}><Play />Run now</Button>}
          {can("WORKFLOW_APPROVE") && <Button variant="outline" onClick={() => deactivate.mutate(undefined)}><Power />Deactivate</Button>}
        </>}
        {workflow && write && <ConfirmButton variant="outline" size="icon" aria-label="Delete workflow" destructive confirmLabel="Delete" title="Delete workflow" description="The workflow and its execution history will be permanently removed." onConfirm={() => remove.mutate(undefined)}><Trash2 /></ConfirmButton>}
      </PageHeader>
      <div className="grid gap-4 xl:grid-cols-[13rem_1fr_17rem]">
        <Card className="h-fit space-y-1.5 p-3">
          <p className="mb-2 text-xs font-medium text-muted-foreground">Steps: drag or click to add</p>
          {(Object.keys(kinds) as Kind[]).map((k) => {
            const Icon = kinds[k].icon;
            return (
              <button key={k} draggable onDragStart={(e) => e.dataTransfer.setData("application/nexora-node", k)} onClick={() => add(k, { x: 250, y: nodes.length * 130 })}
                className="flex w-full cursor-grab items-center gap-2 rounded-lg border bg-card px-3 py-2 text-xs hover:border-primary/50 active:cursor-grabbing">
                <Icon className="size-4 text-primary" />{label(k)}
              </button>
            );
          })}
        </Card>
        <Card className="h-[34rem] overflow-hidden"
          onDragOver={(e) => e.preventDefault()}
          onDrop={(e) => {
            const kind = e.dataTransfer.getData("application/nexora-node") as Kind;
            if (kind in kinds) add(kind, screenToFlowPosition({ x: e.clientX, y: e.clientY }));
          }}>
          <ReactFlow nodes={nodes} edges={edges} nodeTypes={nodeTypes} fitView colorMode={resolvedTheme === "dark" ? "dark" : "light"}
            onNodesChange={(c) => { onNodesChange(c); if (c.some((x) => x.type === "remove" || (x.type === "position" && x.dragging))) setDirty(true); }}
            onEdgesChange={(c) => { onEdgesChange(c); if (c.some((x) => x.type === "remove")) setDirty(true); }}
            onConnect={connect} deleteKeyCode={["Backspace", "Delete"]} proOptions={{ hideAttribution: true }}>
            <Background />
            <Controls />
          </ReactFlow>
        </Card>
        <Card className="h-fit space-y-4 p-4">
          <Field label="Name"><Input value={name} placeholder="Low stock replenishment" onChange={(e) => { setName(e.target.value); setDirty(true); }} /></Field>
          <Field label="Description"><Textarea value={description} onChange={(e) => { setDescription(e.target.value); setDirty(true); }} /></Field>
          {selected ? (
            <div className="space-y-3 border-t pt-4">
              <p className="text-sm font-semibold">{label(selected.data.kind)} settings</p>
              {Object.entries(selected.data.config).map(([key, value]) => (
                <Field key={key} label={label(key)}>
                  {options[key] ? (
                    <Select value={String(value)} onChange={(e) => setConfig(key, e.target.value)}>
                      {options[key].map((o) => <option key={o} value={o}>{o}</option>)}
                    </Select>
                  ) : <Input type={key === "minutes" ? "number" : "text"} value={String(value)} onChange={(e) => setConfig(key, key === "minutes" ? Number(e.target.value) : e.target.value)} />}
                </Field>
              ))}
              <Button variant="outline" size="sm" onClick={() => { setNodes((a) => a.filter((n) => n.id !== selected.id)); setEdges((a) => a.filter((e) => e.source !== selected.id && e.target !== selected.id)); setDirty(true); }}><Trash2 />Remove step</Button>
            </div>
          ) : <p className="border-t pt-4 text-xs text-muted-foreground">Select a step to edit its settings.</p>}
          {workflow && dirty && <p className="text-xs text-warning">Unsaved changes. Saving returns the workflow to draft until it is approved again.</p>}
        </Card>
      </div>
      {workflow && <History workflowId={workflow.id} />}
    </>
  );
}

function History({ workflowId }: { workflowId: string }) {
  const can = usePermission();
  const query = useApiQuery<Execution[]>(`/workflows/executions?workflowId=${workflowId}`);
  const act = useApiMutation((v: { id: string; action: string }) => api(`/workflows/executions/${v.id}/${v.action}`, "POST"), "Execution updated");
  return (
    <Card className="mt-4">
      <div className="flex items-center justify-between border-b px-5 py-3">
        <h2 className="text-sm font-semibold">Execution history</h2>
        <Button variant="ghost" size="sm" onClick={() => query.refetch()}>Refresh</Button>
      </div>
      {!query.data?.length ? <p className="px-5 py-8 text-center text-sm text-muted-foreground">This workflow has not run yet.</p> : (
        <ul className="divide-y">
          {query.data.map((e) => (
            <li key={e.id} className="px-5 py-3 text-xs">
              <div className="flex flex-wrap items-center gap-2">
                <StatusBadge value={e.status} /><span className="text-muted-foreground">{date(e.createdAt)}</span>
                {e.status === "FAILED" && can("WORKFLOW_WRITE") && <Button variant="outline" size="sm" onClick={() => act.mutate({ id: e.id, action: "retry" })}>Retry</Button>}
                {e.status === "WAITING_APPROVAL" && can("WORKFLOW_APPROVE") && <>
                  <Button size="sm" onClick={() => act.mutate({ id: e.id, action: "approve" })}>Approve</Button>
                  <Button variant="outline" size="sm" onClick={() => act.mutate({ id: e.id, action: "reject" })}>Reject</Button>
                </>}
              </div>
              {e.error && <p className="mt-1.5 text-destructive">{e.error}</p>}
              <ol className="mt-1.5 space-y-0.5 text-muted-foreground">
                {e.log.map((l, i) => <li key={i}>{new Date(l.at).toLocaleTimeString()} · {l.message}</li>)}
              </ol>
            </li>
          ))}
        </ul>
      )}
    </Card>
  );
}

export default function WorkflowPage() {
  const { id } = useParams<{ id: string }>();
  const query = useApiQuery<Workflow>(`/workflows/${id}`, id !== "new");
  if (id !== "new") {
    if (query.isError) return <ErrorState error={query.error} retry={() => query.refetch()} />;
    if (query.isPending) return <Skeleton className="h-96" />;
  }
  return (
    <ReactFlowProvider>
      {/* Remount when the saved definition changes so the editor starts from server state. */}
      <Builder key={query.data ? `${query.data.id}:${query.data.updatedAt}` : "new"} workflow={query.data ?? null} />
    </ReactFlowProvider>
  );
}
