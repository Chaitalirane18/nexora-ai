import { screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import DashboardPage from "@/app/(app)/dashboard/page";
import { renderWithQuery } from "./render";

vi.mock("next/navigation", () => ({ useRouter: () => ({ push: vi.fn() }) }));
const { api } = vi.hoisted(() => ({ api: vi.fn() }));
vi.mock("@/lib/api", async (original) => ({ ...(await original<typeof import("@/lib/api")>()), api }));

const dashboard = {
  kpis: { revenue: 1234, cogs: 0, expenses: 100, netProfit: 1134, pendingPayments: 0, outstandingInvoices: 0, outstandingInvoiceCount: 0, customers: 42, products: 7, lowStock: 3, pendingPurchaseOrders: 1 },
  trends: [], revenueByCategory: [{ category: "Bearings", revenue: 1234 }], recentTransactions: [],
  comparison: { currentMonth: 0, previousMonthToDate: 0, previousMonth: 0 },
  indicators: { grossMargin: null, netMargin: null, orders: 0, averageOrderValue: 0, collectionRate: null },
};

describe("dashboard", () => {
  it("renders KPIs from the API with drill-down links", async () => {
    api.mockImplementation((path: string) => Promise.resolve(path.startsWith("/dashboard") ? dashboard
      : { organizationId: "o1", organizations: [{ id: "o1", currency: "USD" }], permissions: [] }));
    renderWithQuery(<DashboardPage />);
    expect(await screen.findByText("42")).toBeInTheDocument();
    expect(screen.getByText("Bearings")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /Low-stock products/ })).toHaveAttribute("href", "/inventory?lowStock=true");
  });

  it("shows an error state when the API fails", async () => {
    api.mockRejectedValue(new Error("Backend offline"));
    renderWithQuery(<DashboardPage />);
    expect(await screen.findByText("Backend offline", {}, { timeout: 4000 })).toBeInTheDocument();
  });
});
