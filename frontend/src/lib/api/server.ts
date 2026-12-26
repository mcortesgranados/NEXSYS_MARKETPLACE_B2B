/**
 * Llamada al API desde Server Components y Route Handlers: lee el access token de la cookie
 * httpOnly y lo envia como Bearer a `NEXSYS_API_BASE_URL/api/v1`. El token nunca sale del servidor.
 */

import { cookies } from "next/headers";
import { parseSession, SESSION_COOKIE } from "@/lib/auth/session";
import { API_BASE_URL } from "@/lib/config";
import { parseProblem, ProblemError } from "@/lib/problem";

export async function serverApiFetch<T>(path: string, init: RequestInit = {}): Promise<T> {
  const store = await cookies();
  const session = parseSession(store.get(SESSION_COOKIE)?.value);
  if (!session) {
    throw new ProblemError({ title: "Sesion no valida", status: 401, code: "UNAUTHENTICATED" }, 401);
  }
  const headers = new Headers(init.headers);
  headers.set("authorization", `Bearer ${session.accessToken}`);
  headers.set("accept", "application/json");
  const target = `${API_BASE_URL}/api/v1${path.startsWith("/") ? path : `/${path}`}`;
  const response = await fetch(target, { ...init, headers, cache: "no-store" });
  if (!response.ok) {
    let body: unknown;
    try {
      body = await response.json();
    } catch {
      body = undefined;
    }
    throw new ProblemError(parseProblem(response.status, body), response.status);
  }
  if (response.status === 204) {
    return undefined as T;
  }
  return (await response.json()) as T;
}
