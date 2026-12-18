import { fireEvent, screen, waitFor } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import { Chat, parseEvents } from "@/features/assistant/chat";
import { renderWithQuery } from "./render";

const { api, authorizedFetch } = vi.hoisted(() => ({ api: vi.fn(), authorizedFetch: vi.fn() }));
vi.mock("@/lib/api", async (original) => ({ ...(await original<typeof import("@/lib/api")>()), api, authorizedFetch }));

describe("parseEvents", () => {
  it("keeps an incomplete event in the buffer", () => {
    const first = parseEvents('event:token\ndata:{"text":"Hel');
    expect(first.events).toEqual([]);
    const second = parseEvents(first.rest + 'lo"}\n\nevent:done\n');
    expect(second.events).toEqual([{ event: "token", data: { text: "Hello" } }]);
    expect(second.rest).toBe("event:done\n");
  });
});

describe("assistant", () => {
  it("labels mock mode", async () => {
    api.mockResolvedValue({ provider: "mock", mock: true });
    renderWithQuery(<Chat conversationId={null} onConversation={() => {}} />);
    expect(await screen.findByText(/no language model is configured/)).toBeInTheDocument();
  });

  it("creates a conversation and sends the question", async () => {
    api.mockImplementation((path: string, method?: string) =>
      Promise.resolve(path === "/ai/conversations" && method === "POST" ? "c1" : path === "/ai/status" ? { mock: false } : []));
    let push!: (text: string) => void, close!: () => void;
    const body = new ReadableStream<Uint8Array>({
      start(c) {
        push = (t) => c.enqueue(new TextEncoder().encode(t));
        close = () => c.close();
      },
    });
    authorizedFetch.mockResolvedValue(new Response(body));
    const onConversation = vi.fn();
    renderWithQuery(<Chat conversationId={null} onConversation={onConversation} />);
    fireEvent.change(screen.getByLabelText("Message"), { target: { value: "What is our revenue?" } });
    fireEvent.click(screen.getByRole("button", { name: "Send" }));
    expect(await screen.findByText("Looking at your data…")).toBeInTheDocument();
    push('event:token\ndata:{"text":"Revenue is 10"}\n\n');
    expect(await screen.findByText("Revenue is 10")).toBeInTheDocument();
    close();
    await waitFor(() => expect(screen.queryByText("Revenue is 10")).not.toBeInTheDocument());
    expect(onConversation).toHaveBeenCalledWith("c1");
    expect(JSON.parse(authorizedFetch.mock.calls[0][1].body)).toEqual({ content: "What is our revenue?" });
  });
});
