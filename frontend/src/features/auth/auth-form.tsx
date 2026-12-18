"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useQueryClient } from "@tanstack/react-query";
import { Sparkles } from "lucide-react";
import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useState } from "react";
import { useForm, type FieldValues, type Resolver } from "react-hook-form";
import { z } from "zod";
import { Button, Card, Field, Input } from "@/components/ui";
import { api, ApiError, setAccessToken } from "@/lib/api";
import { loginSchema, registerSchema } from "@/features/schemas";

type Mode = "login" | "register" | "forgot" | "reset" | "invite";

const password = z.string().min(8, "Password must be at least 8 characters").max(72);
const screens = {
  login: { title: "Sign in to Nexora", submit: "Sign in", schema: loginSchema, path: "/auth/login",
    fields: [["email", "Work email", "email"], ["password", "Password", "password"]] },
  register: { title: "Create your organization", submit: "Create account", schema: registerSchema, path: "/auth/register",
    fields: [["fullName", "Your name", "text"], ["organizationName", "Organization name", "text"], ["email", "Work email", "email"], ["password", "Password", "password"]] },
  forgot: { title: "Reset your password", submit: "Send reset link", schema: z.object({ email: z.string().email("Enter a valid email address") }), path: "/auth/forgot-password",
    fields: [["email", "Work email", "email"]] },
  reset: { title: "Choose a new password", submit: "Update password", schema: z.object({ password }), path: "/auth/reset-password",
    fields: [["password", "New password", "password"]] },
  invite: { title: "Join your team", submit: "Accept invitation", schema: z.object({ fullName: z.string(), password }), path: "/auth/accept-invitation",
    fields: [["fullName", "Your name (new accounts)", "text"], ["password", "Password (your current one if you already have an account)", "password"]] },
} as const;

export function AuthForm({ mode }: { mode: Mode }) {
  const screen = screens[mode];
  const router = useRouter();
  const token = useSearchParams().get("token");
  const client = useQueryClient();
  const [error, setError] = useState<string | null>(null);
  const [sent, setSent] = useState(false);
  const form = useForm<FieldValues>({
    resolver: zodResolver(screen.schema as never) as Resolver<FieldValues>,
    defaultValues: Object.fromEntries(screen.fields.map(([name]) => [name, ""])),
  });

  const submit = form.handleSubmit(async (values) => {
    setError(null);
    try {
      const result = await api<{ accessToken: string } | null>(screen.path, "POST", token ? { ...values, token } : values);
      if (mode === "forgot") return setSent(true);
      if (mode === "reset") return router.replace("/login");
      setAccessToken(result!.accessToken);
      client.clear();
      router.replace("/");
    } catch (e) {
      if (e instanceof ApiError && e.fields) for (const [k, message] of Object.entries(e.fields)) form.setError(k, { message });
      setError((e as Error).message);
    }
  });

  return (
    <div className="grid min-h-screen place-items-center bg-sidebar p-4">
      <Card className="w-full max-w-sm p-7">
        <div className="mb-6 flex items-center gap-2">
          <span className="grid size-9 place-items-center rounded-lg bg-primary text-primary-foreground"><Sparkles className="size-5" /></span>
          <span className="font-semibold tracking-tight">Nexora AI</span>
        </div>
        <h1 className="mb-5 text-lg font-semibold">{screen.title}</h1>
        {sent ? (
          <p className="text-sm text-muted-foreground">If an account exists for that address, a reset link is on its way. It expires in one hour. In local development without SMTP, the link is printed in the backend log.</p>
        ) : (
          <form onSubmit={submit} noValidate className="space-y-4">
            {screen.fields.map(([name, text, type]) => (
              <Field key={name} label={text} error={form.formState.errors[name]?.message as string | undefined}>
                <Input type={type} autoComplete={type === "password" ? (mode === "login" ? "current-password" : "new-password") : name} {...form.register(name)} />
              </Field>
            ))}
            {error && <p role="alert" className="text-sm text-destructive">{error}</p>}
            <Button type="submit" className="w-full" loading={form.formState.isSubmitting}>{screen.submit}</Button>
          </form>
        )}
        <div className="mt-5 flex justify-between text-sm text-primary">
          {mode === "login" ? <><Link href="/register">Create an account</Link><Link href="/forgot-password">Forgot password?</Link></>
            : <Link href="/login">Back to sign in</Link>}
        </div>
      </Card>
    </div>
  );
}
