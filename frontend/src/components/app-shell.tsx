"use client";

import { useQueryClient } from "@tanstack/react-query";
import {
  AlertTriangle, BarChart3, Bell, Bot, Boxes, Building2, Check, ChevronDown, ChevronRight, CreditCard, FileText, GitBranch,
  LayoutDashboard, LineChart, LogOut, Menu, Moon, Package, Receipt, Settings, ShoppingCart, Sparkles, Sun, Truck, Users, Wallet,
} from "lucide-react";
import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { useTheme } from "next-themes";
import { useEffect, useState } from "react";
import { toast } from "sonner";
import { api, getAccessToken, refreshData, refreshSession, setAccessToken } from "@/lib/api";
import { useApiMutation, useApiQuery, useMe } from "@/lib/hooks";
import type { Me, Page } from "@/lib/types";
import { cn, date, label, setDisplayCurrency } from "@/lib/utils";
import { AssistantPanel } from "@/features/assistant/chat";
import { Button, Dropdown, DropdownItem, EmptyState, Modal, Skeleton } from "./ui";

const nav = [
  { group: "Overview", items: [
    { href: "/dashboard", label: "Dashboard", icon: LayoutDashboard, permission: "DASHBOARD_READ" },
    { href: "/reports", label: "Reports", icon: BarChart3, permission: "REPORT_READ" },
  ] },
  { group: "Operations", items: [
    { href: "/customers", label: "Customers", icon: Users, permission: "CUSTOMER_READ" },
    { href: "/suppliers", label: "Suppliers", icon: Truck, permission: "SUPPLIER_READ" },
    { href: "/products", label: "Products", icon: Package, permission: "PRODUCT_READ" },
    { href: "/inventory", label: "Inventory", icon: Boxes, permission: "INVENTORY_READ" },
  ] },
  { group: "Commerce", items: [
    { href: "/sales", label: "Sales orders", icon: ShoppingCart, permission: "SALES_READ" },
    { href: "/invoices", label: "Invoices", icon: Receipt, permission: "SALES_READ" },
    { href: "/purchases", label: "Purchase orders", icon: FileText, permission: "PURCHASE_READ" },
    { href: "/payments", label: "Payments", icon: CreditCard, permission: "PAYMENT_READ" },
    { href: "/expenses", label: "Expenses", icon: Wallet, permission: "EXPENSE_READ" },
  ] },
  { group: "Intelligence", items: [
    { href: "/assistant", label: "AI assistant", icon: Bot, permission: "AI_USE" },
    { href: "/forecasting", label: "Demand forecast", icon: LineChart, permission: "FORECAST_READ" },
    { href: "/anomalies", label: "Anomalies", icon: AlertTriangle, permission: "ANOMALY_READ" },
    { href: "/documents", label: "Documents", icon: FileText, permission: "DOCUMENT_READ" },
    { href: "/workflows", label: "Workflows", icon: GitBranch, permission: "WORKFLOW_READ" },
  ] },
];

type Notification = { id: string; type: string; title: string; body: string; link: string | null; read: boolean; createdAt: string };

function useLiveNotifications(enabled: boolean) {
  const client = useQueryClient();
  // Subscribing to an external system (the WebSocket) is what effects are for.
  useEffect(() => {
    if (!enabled) return;
    let socket: WebSocket | null = null;
    let timer: ReturnType<typeof setTimeout>;
    let stopped = false;
    const connect = () => {
      socket = new WebSocket(process.env.NEXT_PUBLIC_WS_URL ?? "ws://localhost:8080/ws");
      socket.onopen = () => socket?.send(JSON.stringify({ token: getAccessToken() }));
      socket.onmessage = (event) => {
        const message = JSON.parse(event.data);
        if (message.type === "READY") return;
        toast.info(message.title, { description: message.body });
        refreshData(client);
      };
      socket.onclose = (event) => {
        if (stopped) return;
        timer = setTimeout(async () => {
          if (event.code === 1008) await refreshSession();
          if (!stopped) connect();
        }, 5000);
      };
    };
    connect();
    return () => {
      stopped = true;
      clearTimeout(timer);
      socket?.close();
    };
  }, [enabled, client]);
}

function NotificationBell() {
  const router = useRouter();
  const count = useApiQuery<number>("/notifications/unread-count");
  const list = useApiQuery<Page<Notification>>("/notifications?size=8");
  const readAll = useApiMutation(() => api("/notifications/read-all", "POST"));
  return (
    <Dropdown trigger={
      <Button variant="ghost" size="icon" className="relative" aria-label="Notifications">
        <Bell />
        {!!count.data && <span className="absolute right-1 top-1 min-w-4 rounded-full bg-destructive px-1 text-[10px] leading-4 text-white">{count.data > 99 ? "99+" : count.data}</span>}
      </Button>
    }>
      <div className="w-80">
        <div className="flex items-center justify-between px-3 py-2">
          <span className="text-sm font-semibold">Notifications</span>
          {!!count.data && <button className="text-xs text-primary" onClick={() => readAll.mutate(undefined)}>Mark all read</button>}
        </div>
        {!list.data?.items.length ? <EmptyState title="You're all caught up" /> : list.data.items.map((n) => (
          <DropdownItem key={n.id} className="items-start" onSelect={() => {
            api(`/notifications/${n.id}?read=true`, "PUT").then(() => count.refetch());
            if (n.link) router.push(n.link);
          }}>
            <span className={cn("mt-1.5 size-2 shrink-0 rounded-full", n.read ? "bg-transparent" : "bg-primary")} />
            <span className="min-w-0">
              <span className="block truncate font-medium">{n.title}</span>
              <span className="block text-xs text-muted-foreground">{n.body}</span>
              <span className="mt-0.5 block text-[11px] text-muted-foreground">{date(n.createdAt)}</span>
            </span>
          </DropdownItem>
        ))}
        <DropdownItem className="justify-center text-primary" onSelect={() => router.push("/notifications")}>View all</DropdownItem>
      </div>
    </Dropdown>
  );
}

function Sidebar({ me, onNavigate }: { me: Me; onNavigate?: () => void }) {
  const pathname = usePathname();
  const item = (href: string, text: string, Icon: typeof Users) => (
    <Link key={href} href={href} onClick={onNavigate}
      className={cn("flex items-center gap-3 rounded-lg px-3 py-2 text-sm transition-colors hover:bg-sidebar-active hover:text-white",
        pathname === href || pathname.startsWith(href + "/") ? "bg-sidebar-active text-white" : "text-sidebar-foreground")}>
      <Icon className="size-4" />{text}
    </Link>
  );
  return (
    <div className="flex h-full w-60 flex-col bg-sidebar p-3">
      <div className="flex items-center gap-2 px-3 py-3 text-white">
        <span className="grid size-8 place-items-center rounded-lg bg-primary text-primary-foreground"><Sparkles className="size-4" /></span>
        <span className="text-[15px] font-semibold tracking-tight">Nexora AI</span>
      </div>
      <nav className="mt-2 flex-1 space-y-5 overflow-y-auto">
        {nav.map((section) => {
          const items = section.items.filter((i) => me.permissions.includes(i.permission));
          return items.length === 0 ? null : (
            <div key={section.group}>
              <p className="mb-1 px-3 text-[11px] font-medium uppercase tracking-wider text-sidebar-foreground/60">{section.group}</p>
              <div className="space-y-0.5">{items.map((i) => item(i.href, i.label, i.icon))}</div>
            </div>
          );
        })}
      </nav>
      {item("/settings", "Settings", Settings)}
    </div>
  );
}

function Breadcrumbs() {
  const parts = usePathname().split("/").filter(Boolean);
  return (
    <nav aria-label="Breadcrumb" className="hidden items-center gap-1.5 text-sm sm:flex">
      {parts.map((part, i) => {
        const text = /^[0-9a-f-]{36}$/.test(part) ? "Details" : label(part.replaceAll("-", "_"));
        return (
          <span key={i} className="flex items-center gap-1.5">
            {i > 0 && <ChevronRight className="size-3.5 text-muted-foreground" />}
            {i === parts.length - 1 ? <span className="font-medium">{text}</span>
              : <Link className="text-muted-foreground hover:text-foreground" href={"/" + parts.slice(0, i + 1).join("/")}>{text}</Link>}
          </span>
        );
      })}
    </nav>
  );
}

function OrgSwitcher({ me }: { me: Me }) {
  const client = useQueryClient();
  const router = useRouter();
  const [creating, setCreating] = useState(false);
  const [name, setName] = useState("");
  const enter = async (path: string, body: unknown) => {
    try {
      const res = await api<{ accessToken: string }>(path, "POST", body);
      setAccessToken(res.accessToken);
      setCreating(false);
      client.clear();
      router.push("/");
    } catch (e) {
      toast.error((e as Error).message);
    }
  };
  const current = me.organizations.find((o) => o.id === me.organizationId);
  return (
    <>
      <Dropdown trigger={<Button variant="outline" size="sm" className="max-w-56"><Building2 /><span className="truncate">{current?.name}</span><ChevronDown /></Button>}>
        {me.organizations.map((o) => (
          <DropdownItem key={o.id} onSelect={() => o.id !== me.organizationId && enter("/auth/switch-organization", { organizationId: o.id })}>
            <span className="flex-1">{o.name}</span>{o.id === me.organizationId && <Check />}
          </DropdownItem>
        ))}
        <DropdownItem className="text-primary" onSelect={() => setCreating(true)}>Create organization</DropdownItem>
      </Dropdown>
      <Modal open={creating} onOpenChange={setCreating} title="Create organization" description="You will be its administrator.">
        <form className="space-y-4" onSubmit={(e) => { e.preventDefault(); if (name.trim()) enter("/auth/organizations", { name }); }}>
          <input className="h-9 w-full rounded-lg border bg-card px-3 text-sm" placeholder="Organization name" value={name} onChange={(e) => setName(e.target.value)} />
          <div className="flex justify-end"><Button type="submit">Create</Button></div>
        </form>
      </Modal>
    </>
  );
}

export function AppShell({ children }: { children: React.ReactNode }) {
  const me = useMe();
  const router = useRouter();
  const client = useQueryClient();
  const { resolvedTheme, setTheme } = useTheme();
  const [mobileNav, setMobileNav] = useState(false);
  const [assistant, setAssistant] = useState(false);
  useLiveNotifications(!!me.data);
  useEffect(() => {
    if (me.isError) router.replace("/login");
  }, [me.isError, router]);

  if (!me.data) {
    return (
      <div className="flex min-h-screen">
        <div className="hidden w-60 bg-sidebar lg:block" />
        <div className="flex-1 space-y-4 p-8"><Skeleton className="h-8 w-48" /><Skeleton className="h-64" /></div>
      </div>
    );
  }

  // Set before children render so every money() call uses the organization's currency.
  setDisplayCurrency(me.data.organizations.find((o) => o.id === me.data.organizationId)?.currency);

  const logout = async () => {
    await fetch("/api/v1/auth/logout", { method: "POST" });
    setAccessToken(null);
    client.clear();
    router.replace("/login");
  };

  return (
    <div className="flex min-h-screen">
      <aside className="sticky top-0 hidden h-screen lg:block"><Sidebar me={me.data} /></aside>
      {mobileNav && (
        <div className="fixed inset-0 z-30 flex lg:hidden">
          <Sidebar me={me.data} onNavigate={() => setMobileNav(false)} />
          <button className="flex-1 bg-black/40" aria-label="Close menu" onClick={() => setMobileNav(false)} />
        </div>
      )}
      <div className="flex min-w-0 flex-1 flex-col">
        <header className="sticky top-0 z-20 flex h-14 items-center gap-2 border-b bg-card px-4">
          <Button variant="ghost" size="icon" className="lg:hidden" aria-label="Open menu" onClick={() => setMobileNav(true)}><Menu /></Button>
          <Breadcrumbs />
          <div className="ml-auto flex items-center gap-1.5">
            <OrgSwitcher me={me.data} />
            {me.data.permissions.includes("AI_USE") && (
              <Button variant="ghost" size="icon" aria-label="Open AI assistant" onClick={() => setAssistant(true)}><Sparkles /></Button>
            )}
            <NotificationBell />
            <Button variant="ghost" size="icon" aria-label="Toggle theme" onClick={() => setTheme(resolvedTheme === "dark" ? "light" : "dark")}>
              <Sun className="hidden dark:block" /><Moon className="dark:hidden" />
            </Button>
            <Dropdown trigger={<Button variant="ghost" size="icon" className="rounded-full bg-muted text-xs font-semibold" aria-label="Account">{me.data.fullName.split(" ").map((w) => w[0]).slice(0, 2).join("")}</Button>}>
              <div className="px-3 py-2">
                <p className="text-sm font-medium">{me.data.fullName}</p>
                <p className="text-xs text-muted-foreground">{me.data.email} · {label(me.data.role)}</p>
              </div>
              <DropdownItem onSelect={() => router.push("/settings")}><Settings />Settings</DropdownItem>
              <DropdownItem onSelect={logout}><LogOut />Sign out</DropdownItem>
            </Dropdown>
          </div>
        </header>
        <main className="min-w-0 flex-1 p-4 sm:p-6" key={me.data.organizationId}>{children}</main>
      </div>
      {assistant && <AssistantPanel onClose={() => setAssistant(false)} />}
    </div>
  );
}
