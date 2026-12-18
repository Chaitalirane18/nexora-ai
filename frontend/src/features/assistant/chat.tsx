"use client";

import { useQueryClient } from "@tanstack/react-query";
import { Bot, ExternalLink, Info, Loader2, Send, X } from "lucide-react";
import Link from "next/link";
import { useState } from "react";
import { Bar, BarChart, CartesianGrid, ResponsiveContainer, Tooltip, XAxis, YAxis } from "recharts";
import { Button, Card, Skeleton, Textarea } from "@/components/ui";
import { api, authorizedFetch, refreshData } from "@/lib/api";
import { useApiQuery } from "@/lib/hooks";
import type { ToolResult } from "@/lib/types";
import { cn } from "@/lib/utils";

type Message = { id?: string; role: "USER" | "ASSISTANT"; content: string; results: ToolResult[] };

export const suggestions = [
  "What was our revenue this month?",
  "Compare this month's sales with last month.",
  "Which products have the lowest stock?",
  "Which customers have outstanding payments?",
  "Which suppliers have the highest purchase volume?",
  "Show our top-performing products.",
  "Why did sales decrease?",
  "Summarize pending purchase orders.",
];

type StreamEvent = { event: string; data: Record<string, unknown> };

/** Parses complete server-sent events out of a buffer and returns them with the unconsumed remainder. */
export function parseEvents(buffer: string): { events: StreamEvent[]; rest: string } {
  const blocks = buffer.split(/\r?\n\r?\n/);
  const rest = blocks.pop() ?? "";
  const events: StreamEvent[] = [];
  for (const block of blocks) {
    let event = "message";
    const data: string[] = [];
    for (const line of block.split(/\r?\n/)) {
      if (line.startsWith("event:")) event = line.slice(6).trim();
      else if (line.startsWith("data:")) data.push(line.slice(5));
    }
    if (data.length) events.push({ event, data: JSON.parse(data.join("\n")) });
  }
  return { events, rest };
}

function ResultCard({ result }: { result: ToolResult }) {
  return (
    <Card className="mt-3 overflow-hidden text-xs">
      <div className="border-b px-3 py-2 font-medium">{result.title}</div>
      {result.chart && result.rows.length > 1 && (
        <div className="p-2">
          <ResponsiveContainer width="100%" height={190}>
            <BarChart data={result.rows.map((r) => ({ name: r[result.chart!.x], value: Number(r[result.chart!.y]) }))}>
              <CartesianGrid stroke="var(--border)" vertical={false} />
              <XAxis dataKey="name" tick={{ fontSize: 10, fill: "var(--muted-foreground)" }} tickLine={false} axisLine={false} />
              <YAxis tick={{ fontSize: 10, fill: "var(--muted-foreground)" }} tickLine={false} axisLine={false} width={44} />
              <Tooltip contentStyle={{ background: "var(--card)", border: "1px solid var(--border)", borderRadius: 8 }} cursor={{ fill: "var(--muted)" }} />
              <Bar name={result.columns[result.chart.y]} dataKey="value" fill="var(--chart-1)" radius={[3, 3, 0, 0]} />
            </BarChart>
          </ResponsiveContainer>
        </div>
      )}
      {result.rows.length > 0 && (
        <div className="max-h-56 overflow-auto">
          <table className="w-full">
            <thead><tr className="border-b bg-muted/50">{result.columns.map((c) => <th key={c} className="px-3 py-1.5 text-left font-medium">{c}</th>)}</tr></thead>
            <tbody>
              {result.rows.map((row, i) => (
                <tr key={i} className="border-b last:border-0">{row.map((v, j) => <td key={j} className="px-3 py-1.5 align-top tabular-nums">{v ?? "—"}</td>)}</tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      <div className="space-y-1 border-t px-3 py-2 text-muted-foreground">
        <p>{result.calculation}</p>
        {result.sources.map((s) => (
          <Link key={s.href + s.label} href={s.href} className="mr-3 inline-flex items-center gap-1 text-primary"><ExternalLink className="size-3" />{s.label}</Link>
        ))}
      </div>
    </Card>
  );
}

function Bubble({ message }: { message: Message }) {
  const user = message.role === "USER";
  return (
    <div className={cn("flex", user && "justify-end")}>
      <div className={cn("max-w-[92%]", user ? "rounded-xl bg-primary px-4 py-2 text-sm text-primary-foreground" : "w-full")}>
        {user ? message.content : (
          <>
            <div data-testid="assistant-message" className="whitespace-pre-wrap text-sm leading-relaxed">{message.content}</div>
            {message.results.map((r, i) => <ResultCard key={i} result={r} />)}
          </>
        )}
      </div>
    </div>
  );
}

/** The conversation view. History comes from the API; the in-flight exchange is local state until it is saved. */
export function Chat({ conversationId, onConversation }: { conversationId: string | null; onConversation: (id: string) => void }) {
  const client = useQueryClient();
  const path = `/ai/conversations/${conversationId}/messages`;
  const history = useApiQuery<Message[]>(path, !!conversationId);
  const status = useApiQuery<{ provider: string; mock: boolean }>("/ai/status");
  const [input, setInput] = useState("");
  const [pending, setPending] = useState<{ question: string; answer: Message } | null>(null);
  const [error, setError] = useState<string | null>(null);

  const ask = async (question: string) => {
    if (!question.trim() || pending) return;
    setError(null);
    setInput("");
    setPending({ question, answer: { role: "ASSISTANT", content: "", results: [] } });
    const update = (fn: (m: Message) => Message) => setPending((p) => p && { ...p, answer: fn(p.answer) });
    let id = conversationId;
    try {
      if (!id) {
        id = await api<string>("/ai/conversations", "POST");
        onConversation(id);
      }
      const res = await authorizedFetch(`/ai/conversations/${id}/messages`, {
        method: "POST",
        headers: { "Content-Type": "application/json", Accept: "text/event-stream" },
        body: JSON.stringify({ content: question }),
      });
      const reader = res.body!.getReader();
      const decoder = new TextDecoder();
      let buffer = "";
      for (;;) {
        const { done, value } = await reader.read();
        if (done) break;
        const parsed = parseEvents(buffer + decoder.decode(value, { stream: true }));
        buffer = parsed.rest;
        for (const e of parsed.events) {
          if (e.event === "token") update((m) => ({ ...m, content: m.content + (e.data.text as string) }));
          else if (e.event === "result") update((m) => ({ ...m, results: [...m.results, e.data as unknown as ToolResult] }));
          else if (e.event === "error") setError(e.data.message as string);
        }
      }
    } catch (e) {
      setError((e as Error).message);
      setInput(question);
    }
    if (id) await refreshData(client);
    setPending(null);
  };

  const saved = history.data ?? [];
  // While streaming, the server may already return the just-saved question; show it once.
  const shown = pending && saved.at(-1)?.role === "USER" && saved.at(-1)?.content === pending.question ? saved.slice(0, -1) : saved;

  return (
    <div className="flex h-full min-h-0 flex-col">
      {status.data?.mock && (
        <div className="flex items-start gap-2 border-b bg-warning/10 px-4 py-2 text-xs text-warning">
          <Info className="mt-0.5 size-3.5 shrink-0" />
          <span>Demo mode: no language model is configured. Answers are assembled by a rule-based router from your live data. Set AI_PROVIDER and AI_API_KEY to use a real model.</span>
        </div>
      )}
      <div className="min-h-0 flex-1 space-y-5 overflow-y-auto p-4">
        {conversationId && history.isPending && !pending ? <Skeleton className="h-24" /> : null}
        {shown.length === 0 && !pending && !(conversationId && history.isPending) && (
          <div className="mx-auto max-w-lg py-8 text-center">
            <Bot className="mx-auto size-10 text-primary" strokeWidth={1.5} />
            <h2 className="mt-3 font-semibold">Ask about your business</h2>
            <p className="mt-1 text-sm text-muted-foreground">Answers use only the data your role is allowed to see.</p>
            <div className="mt-5 grid gap-2 text-left sm:grid-cols-2">
              {suggestions.map((s) => (
                <button key={s} onClick={() => ask(s)} className="rounded-lg border bg-card px-3 py-2 text-xs transition-colors hover:border-primary/50">{s}</button>
              ))}
            </div>
          </div>
        )}
        {shown.map((m, i) => <Bubble key={m.id ?? i} message={m} />)}
        {pending && (
          <>
            <Bubble message={{ role: "USER", content: pending.question, results: [] }} />
            {pending.answer.content || pending.answer.results.length ? <Bubble message={pending.answer} />
              : <div className="flex items-center gap-2 text-sm text-muted-foreground"><Loader2 className="size-4 animate-spin" />Looking at your data…</div>}
          </>
        )}
        {error && <p role="alert" className="text-sm text-destructive">{error}</p>}
      </div>
      <form className="flex items-end gap-2 border-t p-3" onSubmit={(e) => { e.preventDefault(); ask(input); }}>
        <Textarea className="min-h-10 resize-none" rows={1} placeholder="Ask a question about your business" aria-label="Message" value={input} maxLength={4000}
          onChange={(e) => setInput(e.target.value)}
          onKeyDown={(e) => { if (e.key === "Enter" && !e.shiftKey) { e.preventDefault(); ask(input); } }} />
        <Button type="submit" size="icon" className="size-10" aria-label="Send" disabled={!input.trim() || !!pending}><Send /></Button>
      </form>
    </div>
  );
}

export function AssistantPanel({ onClose }: { onClose: () => void }) {
  const [conversationId, setConversationId] = useState<string | null>(null);
  return (
    <div className="fixed inset-y-0 right-0 z-30 flex w-full max-w-md flex-col border-l bg-card shadow-lg">
      <div className="flex h-14 items-center justify-between border-b px-4">
        <span className="flex items-center gap-2 text-sm font-semibold"><Bot className="size-4 text-primary" />Nexora assistant</span>
        <Button variant="ghost" size="icon" aria-label="Close assistant" onClick={onClose}><X /></Button>
      </div>
      <div className="min-h-0 flex-1"><Chat conversationId={conversationId} onConversation={setConversationId} /></div>
    </div>
  );
}
