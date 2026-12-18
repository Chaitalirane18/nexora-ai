import { fireEvent, render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import { ConfirmButton, EmptyState, ErrorState, StatusBadge } from "@/components/ui";

describe("ui components", () => {
  it("renders a readable status", () => {
    render(<StatusBadge value="PARTIALLY_PAID" />);
    expect(screen.getByText(/partially paid/i)).toBeInTheDocument();
  });

  it("renders empty states", () => {
    render(<EmptyState title="No customers found" description="Add one." />);
    expect(screen.getByText("No customers found")).toBeInTheDocument();
  });

  it("lets the user retry from an error state", () => {
    const retry = vi.fn();
    render(<ErrorState error={new Error("Server unavailable")} retry={retry} />);
    expect(screen.getByText("Server unavailable")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button"));
    expect(retry).toHaveBeenCalledOnce();
  });

  it("does not run a destructive action until it is confirmed", () => {
    const onConfirm = vi.fn();
    render(<ConfirmButton title="Delete customer" description="Sure?" confirmLabel="Delete it" destructive onConfirm={onConfirm}>Remove</ConfirmButton>);
    fireEvent.click(screen.getByRole("button", { name: "Remove" }));
    expect(onConfirm).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole("button", { name: "Delete it" }));
    expect(onConfirm).toHaveBeenCalledOnce();
  });
});
