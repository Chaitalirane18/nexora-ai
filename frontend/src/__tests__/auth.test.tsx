import { fireEvent, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { AuthForm } from "@/features/auth/auth-form";
import { renderWithQuery } from "./render";

const replace = vi.fn();
vi.mock("next/navigation", () => ({
  useRouter: () => ({ replace }),
  useSearchParams: () => new URLSearchParams(),
}));
const { api, setAccessToken } = vi.hoisted(() => ({ api: vi.fn(), setAccessToken: vi.fn() }));
vi.mock("@/lib/api", async (original) => ({ ...(await original<typeof import("@/lib/api")>()), api, setAccessToken }));

const fill = (label: string, value: string) => fireEvent.change(screen.getByLabelText(label), { target: { value } });

describe("auth flow", () => {
  beforeEach(() => vi.clearAllMocks());

  it("validates before calling the API", async () => {
    renderWithQuery(<AuthForm mode="login" />);
    fill("Work email", "not-an-email");
    fireEvent.click(screen.getByRole("button", { name: "Sign in" }));
    expect(await screen.findByText(/valid email/i)).toBeInTheDocument();
    expect(api).not.toHaveBeenCalled();
  });

  it("stores the access token and enters the app on success", async () => {
    api.mockResolvedValue({ accessToken: "abc" });
    renderWithQuery(<AuthForm mode="login" />);
    fill("Work email", "a@b.co");
    fill("Password", "correct-horse");
    fireEvent.click(screen.getByRole("button", { name: "Sign in" }));
    await waitFor(() => expect(replace).toHaveBeenCalledWith("/"));
    expect(setAccessToken).toHaveBeenCalledWith("abc");
  });

  it("shows the server error on failure", async () => {
    api.mockRejectedValue(new Error("Invalid email or password"));
    renderWithQuery(<AuthForm mode="login" />);
    fill("Work email", "a@b.co");
    fill("Password", "wrong-password");
    fireEvent.click(screen.getByRole("button", { name: "Sign in" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("Invalid email or password");
    expect(replace).not.toHaveBeenCalled();
  });
});
