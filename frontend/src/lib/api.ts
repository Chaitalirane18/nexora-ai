const BASE = "/api/v1";

let accessToken: string | null = null;
let refreshing: Promise<boolean> | null = null;

export class ApiError extends Error {
  constructor(
    message: string,
    public status: number,
    public code: string,
    public fields?: Record<string, string>,
  ) {
    super(message);
  }
}

export function getAccessToken() {
  return accessToken;
}

export function setAccessToken(token: string | null) {
  accessToken = token;
}

async function performRefresh(): Promise<boolean> {
  const res = await fetch(`${BASE}/auth/refresh`, { method: "POST" });
  if (!res.ok) {
    accessToken = null;
    return false;
  }
  accessToken = (await res.json()).data.accessToken;
  return true;
}

/** Single-flight refresh. The Web Lock also serialises tabs, since refresh tokens are single-use. */
export function refreshSession(): Promise<boolean> {
  refreshing ??= (
    typeof navigator !== "undefined" && navigator.locks
      ? navigator.locks.request("nexora-refresh", performRefresh)
      : performRefresh()
  ).finally(() => {
    refreshing = null;
  }) as Promise<boolean>;
  return refreshing;
}

async function toError(res: Response): Promise<ApiError> {
  try {
    const body = await res.json();
    if (body?.error) return new ApiError(body.error.message, res.status, body.error.code, body.error.fields ?? undefined);
  } catch {
    // not JSON
  }
  return new ApiError(res.status >= 500 ? "The server is unavailable. Please try again." : res.statusText, res.status, "HTTP_ERROR");
}

export async function authorizedFetch(path: string, init: RequestInit = {}): Promise<Response> {
  const isPublic = /^\/auth\/(login|register|forgot-password|reset-password|accept-invitation)$/.test(path);
  if (!accessToken && !isPublic) await refreshSession();
  const send = () => {
    const headers = new Headers(init.headers);
    if (accessToken && !isPublic) headers.set("Authorization", `Bearer ${accessToken}`);
    return fetch(BASE + path, { ...init, headers });
  };
  let res = await send();
  if (res.status === 401 && !isPublic && (await refreshSession())) res = await send();
  if (!res.ok) throw await toError(res);
  return res;
}

export async function api<T = void>(path: string, method = "GET", body?: unknown): Promise<T> {
  const res = await authorizedFetch(path, {
    method,
    headers: body === undefined ? undefined : { "Content-Type": "application/json" },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  return (await res.json()).data as T;
}

export async function upload<T>(path: string, form: FormData): Promise<T> {
  const res = await authorizedFetch(path, { method: "POST", body: form });
  return (await res.json()).data as T;
}

export async function download(path: string, filename: string) {
  const url = URL.createObjectURL(await (await authorizedFetch(path)).blob());
  const a = document.createElement("a");
  a.href = url;
  a.download = filename;
  a.click();
  URL.revokeObjectURL(url);
}

/** Builds a query string, leaving out empty values. */
export function qs(params: Record<string, string | number | boolean | null | undefined>) {
  const s = new URLSearchParams();
  for (const [k, v] of Object.entries(params)) if (v !== null && v !== undefined && v !== "" && v !== false) s.set(k, String(v));
  const out = s.toString();
  return out ? `?${out}` : "";
}

/**
 * Refetches all API-backed queries after data changed. In-flight requests are cancelled first:
 * invalidateQueries alone reuses a query's initial fetch, which may predate the change.
 */
export async function refreshData(client: import("@tanstack/react-query").QueryClient) {
  await client.cancelQueries({ queryKey: ["api"] });
  await client.invalidateQueries({ queryKey: ["api"] });
}
