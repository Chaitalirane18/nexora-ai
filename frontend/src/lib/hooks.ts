"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { refreshData, api } from "./api";
import type { Me } from "./types";

export function useMe() {
  return useQuery({ queryKey: ["me"], queryFn: () => api<Me>("/auth/me"), staleTime: 60_000, retry: false });
}

export function usePermission() {
  const { data } = useMe();
  return (code: string) => data?.permissions.includes(code) ?? false;
}

export function useApiQuery<T>(path: string, enabled = true) {
  return useQuery({ queryKey: ["api", path], queryFn: () => api<T>(path), enabled });
}

/** A write operation that shows a toast and refreshes every API-backed query on success. */
export function useApiMutation<V, T = void>(fn: (vars: V) => Promise<T>, message?: string, onDone?: (result: T) => void) {
  const client = useQueryClient();
  return useMutation({
    mutationFn: fn,
    onSuccess: (result) => {
      refreshData(client);
      if (message) toast.success(message);
      onDone?.(result);
    },
    onError: (error: Error) => toast.error(error.message),
  });
}
