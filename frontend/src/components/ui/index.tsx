"use client";

/** shadcn/ui-style primitives, built on Radix and themed through CSS variables. */
import { cva, type VariantProps } from "class-variance-authority";
import { AlertCircle, Inbox, Loader2, X } from "lucide-react";
import { Dialog as D, DropdownMenu as M, Slot } from "radix-ui";
import * as React from "react";
import { cn, label as humanize } from "@/lib/utils";

const buttonVariants = cva(
  "inline-flex items-center justify-center gap-2 whitespace-nowrap rounded-lg text-sm font-medium transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary/50 disabled:pointer-events-none disabled:opacity-50 [&_svg]:size-4 [&_svg]:shrink-0",
  {
    variants: {
      variant: {
        default: "bg-primary text-primary-foreground hover:bg-primary/90 shadow-sm",
        outline: "border bg-card hover:bg-muted",
        ghost: "hover:bg-muted",
        destructive: "bg-destructive text-white hover:bg-destructive/90",
      },
      size: { default: "h-9 px-4", sm: "h-8 px-3", icon: "size-9" },
    },
    defaultVariants: { variant: "default", size: "default" },
  },
);

export function Button({
  className, variant, size, asChild, loading, children, ...props
}: React.ComponentProps<"button"> & VariantProps<typeof buttonVariants> & { asChild?: boolean; loading?: boolean }) {
  const cls = cn(buttonVariants({ variant, size }), className);
  if (asChild) return <Slot.Root className={cls} {...props}>{children}</Slot.Root>;
  return (
    <button type="button" className={cls} {...props} disabled={props.disabled || loading}>
      {loading && <Loader2 className="animate-spin" />}
      {children}
    </button>
  );
}

const field = "w-full rounded-lg border bg-card px-3 text-sm outline-none transition-shadow placeholder:text-muted-foreground focus:ring-2 focus:ring-primary/40 disabled:opacity-60";

export function Input({ className, ...props }: React.ComponentProps<"input">) {
  return <input className={cn(field, "h-9", className)} {...props} />;
}

export function Textarea({ className, ...props }: React.ComponentProps<"textarea">) {
  return <textarea className={cn(field, "min-h-20 py-2", className)} {...props} />;
}

export function Select({ className, ...props }: React.ComponentProps<"select">) {
  return <select className={cn(field, "h-9", className)} {...props} />;
}

export function Field({ label, error, children }: { label: string; error?: string; children: React.ReactNode }) {
  return (
    <label className="block space-y-1.5">
      <span className="text-sm font-medium">{label}</span>
      {children}
      {error && <span role="alert" className="block text-xs text-destructive">{error}</span>}
    </label>
  );
}

export function Card({ className, ...props }: React.ComponentProps<"div">) {
  return <div className={cn("rounded-xl border bg-card shadow-xs", className)} {...props} />;
}

const tones: Record<string, string> = {
  success: "bg-success/10 text-success",
  warning: "bg-warning/10 text-warning",
  danger: "bg-destructive/10 text-destructive",
  info: "bg-primary/10 text-primary",
  neutral: "bg-muted text-muted-foreground",
};
const statusTones: Record<string, keyof typeof tones> = {
  ACTIVE: "success", PAID: "success", CONFIRMED: "success", RECEIVED: "success", COMPLETED: "success", PROCESSED: "success", RESOLVED: "success", INCOMING: "success",
  PENDING_APPROVAL: "warning", PARTIALLY_PAID: "warning", PARTIALLY_RECEIVED: "warning", WAITING_APPROVAL: "warning", WAITING_DELAY: "warning", MEDIUM: "warning", INVESTIGATING: "warning",
  UNPAID: "danger", FAILED: "danger", HIGH: "danger", OVERDUE: "danger", REJECTED: "danger",
  APPROVED: "info", PENDING: "info", RUNNING: "info", OPEN: "info", OUTGOING: "info",
};

export function StatusBadge({ value }: { value: string | null | undefined }) {
  if (!value) return <span className="text-muted-foreground">—</span>;
  return <span className={cn("inline-flex rounded-full px-2 py-0.5 text-xs font-medium", tones[statusTones[value] ?? "neutral"])}>{humanize(value)}</span>;
}

export function Skeleton({ className }: { className?: string }) {
  return <div className={cn("animate-pulse rounded-md bg-muted", className)} />;
}

export function EmptyState({ title, description, action }: { title: string; description?: string; action?: React.ReactNode }) {
  return (
    <div className="flex flex-col items-center gap-2 px-6 py-14 text-center">
      <Inbox className="size-9 text-muted-foreground" strokeWidth={1.5} />
      <p className="font-medium">{title}</p>
      {description && <p className="max-w-sm text-sm text-muted-foreground">{description}</p>}
      {action && <div className="mt-2">{action}</div>}
    </div>
  );
}

export function ErrorState({ error, retry }: { error: Error; retry?: () => void }) {
  return (
    <div className="flex flex-col items-center gap-2 px-6 py-14 text-center">
      <AlertCircle className="size-9 text-destructive" strokeWidth={1.5} />
      <p className="font-medium">Something went wrong</p>
      <p className="max-w-sm text-sm text-muted-foreground">{error.message}</p>
      {retry && <Button variant="outline" size="sm" className="mt-2" onClick={retry}>Try again</Button>}
    </div>
  );
}

export function Modal({
  open, onOpenChange, title, description, children, wide,
}: { open: boolean; onOpenChange: (open: boolean) => void; title: string; description?: string; children: React.ReactNode; wide?: boolean }) {
  return (
    <D.Root open={open} onOpenChange={onOpenChange}>
      <D.Portal>
        <D.Overlay className="fixed inset-0 z-40 bg-black/40" />
        <D.Content
          {...(description ? {} : { "aria-describedby": undefined })}
          className={cn("fixed left-1/2 top-1/2 z-50 max-h-[90vh] w-[calc(100%-2rem)] -translate-x-1/2 -translate-y-1/2 overflow-y-auto rounded-xl border bg-card p-6 shadow-lg", wide ? "max-w-2xl" : "max-w-md")}
        >
          <div className="mb-4 flex items-start justify-between gap-4">
            <div>
              <D.Title className="text-lg font-semibold">{title}</D.Title>
              {description && <D.Description className="mt-1 text-sm text-muted-foreground">{description}</D.Description>}
            </div>
            <D.Close className="rounded-md p-1 hover:bg-muted" aria-label="Close"><X className="size-4" /></D.Close>
          </div>
          {children}
        </D.Content>
      </D.Portal>
    </D.Root>
  );
}

export function ConfirmButton({
  title, description, confirmLabel = "Confirm", destructive, onConfirm, children, ...button
}: { title: string; description: string; confirmLabel?: string; destructive?: boolean; onConfirm: () => void } & React.ComponentProps<typeof Button>) {
  const [open, setOpen] = React.useState(false);
  return (
    <>
      <Button {...button} onClick={() => setOpen(true)}>{children}</Button>
      <Modal open={open} onOpenChange={setOpen} title={title} description={description}>
        <div className="flex justify-end gap-2">
          <Button variant="outline" onClick={() => setOpen(false)}>Cancel</Button>
          <Button variant={destructive ? "destructive" : "default"} onClick={() => { setOpen(false); onConfirm(); }}>{confirmLabel}</Button>
        </div>
      </Modal>
    </>
  );
}

export function Dropdown({ trigger, children }: { trigger: React.ReactNode; children: React.ReactNode }) {
  return (
    <M.Root>
      <M.Trigger asChild>{trigger}</M.Trigger>
      <M.Portal>
        <M.Content align="end" sideOffset={6} className="z-50 min-w-48 rounded-lg border bg-card p-1 shadow-md">{children}</M.Content>
      </M.Portal>
    </M.Root>
  );
}

export function DropdownItem({ className, ...props }: React.ComponentProps<typeof M.Item>) {
  return <M.Item className={cn("flex cursor-pointer items-center gap-2 rounded-md px-3 py-2 text-sm outline-none data-[highlighted]:bg-muted [&_svg]:size-4", className)} {...props} />;
}

export function PageHeader({ title, description, children }: { title: string; description?: string; children?: React.ReactNode }) {
  return (
    <div className="mb-6 flex flex-wrap items-end justify-between gap-3">
      <div>
        <h1 className="text-xl font-semibold tracking-tight">{title}</h1>
        {description && <p className="mt-1 text-sm text-muted-foreground">{description}</p>}
      </div>
      {children && <div className="flex flex-wrap gap-2">{children}</div>}
    </div>
  );
}
