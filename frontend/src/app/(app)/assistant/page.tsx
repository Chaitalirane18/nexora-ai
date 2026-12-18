"use client";

import { MessageSquare, Plus, Trash2 } from "lucide-react";
import { useState } from "react";
import { Button, Card, ConfirmButton } from "@/components/ui";
import { Chat } from "@/features/assistant/chat";
import { api } from "@/lib/api";
import { useApiMutation, useApiQuery } from "@/lib/hooks";
import { cn } from "@/lib/utils";

type Conversation = { id: string; title: string };

export default function AssistantPage() {
  const [selected, setSelected] = useState<string | null>(null);
  const conversations = useApiQuery<Conversation[]>("/ai/conversations");
  const remove = useApiMutation((id: string) => api(`/ai/conversations/${id}`, "DELETE"), "Conversation deleted", () => setSelected(null));
  return (
    <Card className="flex h-[calc(100vh-6.5rem)] overflow-hidden">
      <aside className="hidden w-64 shrink-0 flex-col border-r md:flex">
        <div className="p-3"><Button variant="outline" className="w-full" onClick={() => setSelected(null)}><Plus />New conversation</Button></div>
        <div className="flex-1 space-y-0.5 overflow-y-auto px-2 pb-3">
          {conversations.data?.length === 0 && <p className="px-3 py-6 text-center text-xs text-muted-foreground">No conversations yet</p>}
          {conversations.data?.map((c) => (
            <div key={c.id} className={cn("group flex items-center rounded-lg", c.id === selected ? "bg-muted" : "hover:bg-muted/60")}>
              <button className="flex min-w-0 flex-1 items-center gap-2 px-3 py-2 text-left text-sm" onClick={() => setSelected(c.id)}>
                <MessageSquare className="size-4 shrink-0 text-muted-foreground" /><span className="truncate">{c.title}</span>
              </button>
              <ConfirmButton variant="ghost" size="icon" className="opacity-0 focus-visible:opacity-100 group-hover:opacity-100" aria-label="Delete conversation" destructive confirmLabel="Delete"
                title="Delete conversation" description="The conversation and its messages will be permanently removed." onConfirm={() => remove.mutate(c.id)}><Trash2 /></ConfirmButton>
            </div>
          ))}
        </div>
      </aside>
      <div className="min-w-0 flex-1"><Chat conversationId={selected} onConversation={setSelected} /></div>
    </Card>
  );
}
