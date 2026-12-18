"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { useForm, type FieldValues, type Resolver } from "react-hook-form";
import { toast } from "sonner";
import { useQueryClient } from "@tanstack/react-query";
import type { z } from "zod";
import { ApiError, refreshData } from "@/lib/api";
import { Button, Field, Input, Modal, Select, Textarea } from "./ui";

export type FieldSpec = {
  name: string;
  label: string;
  type?: "text" | "email" | "password" | "number" | "date" | "textarea" | "select";
  options?: { value: string; label: string }[];
  placeholder?: string;
};

type Props = {
  title: string;
  description?: string;
  trigger: (open: () => void) => React.ReactNode;
  schema: z.ZodTypeAny;
  fields: FieldSpec[];
  defaults: FieldValues;
  submitLabel?: string;
  successMessage: string;
  onSubmit: (values: FieldValues) => Promise<unknown>;
};

/** Create/edit dialog: React Hook Form + Zod on the client, field errors from the API on submit. */
export function FormDialog({ title, description, trigger, schema, fields, defaults, submitLabel = "Save", successMessage, onSubmit }: Props) {
  const [open, setOpen] = useState(false);
  const client = useQueryClient();
  const form = useForm<FieldValues>({ resolver: zodResolver(schema as never) as Resolver<FieldValues>, defaultValues: defaults });

  const submit = form.handleSubmit(async (values) => {
    try {
      await onSubmit(values);
      toast.success(successMessage);
      setOpen(false);
      refreshData(client);
    } catch (e) {
      if (e instanceof ApiError && e.fields) {
        for (const [name, message] of Object.entries(e.fields)) form.setError(name, { message });
      }
      toast.error((e as Error).message);
    }
  });

  return (
    <>
      {trigger(() => { form.reset(defaults); setOpen(true); })}
      <Modal open={open} onOpenChange={setOpen} title={title} description={description}>
        <form onSubmit={submit} noValidate className="space-y-4">
          {fields.map((f) => {
            const error = form.formState.errors[f.name]?.message as string | undefined;
            const reg = form.register(f.name);
            return (
              <Field key={f.name} label={f.label} error={error}>
                {f.type === "textarea" ? <Textarea {...reg} placeholder={f.placeholder} />
                  : f.type === "select" ? (
                    <Select {...reg}>
                      {f.options?.map((o) => <option key={o.value} value={o.value}>{o.label}</option>)}
                    </Select>
                  ) : <Input {...reg} type={f.type ?? "text"} step={f.type === "number" ? "any" : undefined} placeholder={f.placeholder} />}
              </Field>
            );
          })}
          <div className="flex justify-end gap-2 pt-2">
            <Button variant="outline" onClick={() => setOpen(false)}>Cancel</Button>
            <Button type="submit" loading={form.formState.isSubmitting}>{submitLabel}</Button>
          </div>
        </form>
      </Modal>
    </>
  );
}
