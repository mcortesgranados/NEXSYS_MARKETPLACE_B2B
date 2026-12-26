/**
 * Cliente API del navegador: todas las llamadas van al BFF-lite del propio portal (`/api/bff/...`),
 * que reenvia con el token de la cookie httpOnly. Aqui no hay tokens ni logica de negocio: solo
 * `ProblemDetail` -> `ProblemError`.
 */

import { parseProblem, ProblemError } from "@/lib/problem";
import type { Fetcher } from "@/lib/auth/oidc";

const BFF_PREFIX = "/api/bff";

async function readJson(response: Response): Promise<unknown> {
  const contentType = response.headers.get("content-type") ?? "";
  if (!contentType.includes("json")) {
    return undefined;
  }
  try {
    return await response.json();
  } catch {
    return undefined;
  }
}

export async function fetchApi<T>(path: string, init: RequestInit = {}, fetcher: Fetcher = fetch): Promise<T> {
  const target = path.startsWith("/") ? `${BFF_PREFIX}${path}` : `${BFF_PREFIX}/${path}`;
  const headers = new Headers(init.headers);
  headers.set("accept", "application/json");
  const response = await fetcher(target, { ...init, headers, credentials: "same-origin" });
  if (!response.ok) {
    const retryAfter = Number(response.headers.get("retry-after") ?? "");
    const problem = parseProblem(response.status, await readJson(response));
    throw new ProblemError(problem, response.status, Number.isFinite(retryAfter) ? retryAfter : undefined);
  }
  if (response.status === 204) {
    return undefined as T;
  }
  return (await response.json()) as T;
}
