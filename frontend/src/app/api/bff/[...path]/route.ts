import { NextResponse, type NextRequest } from "next/server";
import { SESSION_COOKIE, parseSession } from "@/lib/auth/session";
import { API_BASE_URL } from "@/lib/config";

export const dynamic = "force-dynamic";

const ALLOWED_METHODS = new Set(["GET", "POST", "PUT", "PATCH", "DELETE"]);

/** Cabeceras que el BFF reenvia al API: las del contrato (idempotencia, ETag, correlacion) y ninguna de sesion. */
const FORWARDED_REQUEST_HEADERS = ["accept", "content-type", "idempotency-key", "if-match", "x-correlation-id"];
const FORWARDED_RESPONSE_HEADERS = [
  "content-type",
  "etag",
  "location",
  "idempotency-replayed",
  "retry-after",
  "x-correlation-id"
];

function problem(status: number, code: string, title: string): NextResponse {
  return NextResponse.json(
    { title, status, code, correlationId: crypto.randomUUID() },
    { status, headers: { "content-type": "application/problem+json" } }
  );
}

/**
 * BFF-lite (11 §3): reenvia la peticion al API con el Bearer de la cookie httpOnly. Sin identidad de
 * servicio y sin logica de negocio: solo transporte y reenvio de las cabeceras del contrato.
 */
async function proxy(request: NextRequest, context: { params: Promise<{ path: string[] }> }) {
  if (!ALLOWED_METHODS.has(request.method)) {
    return problem(405, "METHOD_NOT_ALLOWED", "Metodo no soportado");
  }
  const session = parseSession(request.cookies.get(SESSION_COOKIE)?.value);
  if (!session) {
    return problem(401, "UNAUTHENTICATED", "Sesion no valida");
  }
  const { path } = await context.params;
  const target = `${API_BASE_URL}/api/v1/${path.map((segment) => encodeURIComponent(segment)).join("/")}${request.nextUrl.search}`;

  const headers = new Headers({
    authorization: `Bearer ${session.accessToken}`,
    accept: "application/json"
  });
  for (const name of FORWARDED_REQUEST_HEADERS) {
    const value = request.headers.get(name);
    if (value) {
      headers.set(name, value);
    }
  }
  const hasBody = request.method !== "GET";
  const body = hasBody ? await request.arrayBuffer() : undefined;

  let upstream: Response;
  try {
    upstream = await fetch(target, { method: request.method, headers, body, cache: "no-store", redirect: "manual" });
  } catch {
    return problem(502, "INTERNAL_ERROR", "El API no responde");
  }

  const responseHeaders = new Headers();
  for (const name of FORWARDED_RESPONSE_HEADERS) {
    const value = upstream.headers.get(name);
    if (value) {
      responseHeaders.set(name, value);
    }
  }
  const payload = upstream.status === 204 || upstream.status === 304 ? null : upstream.body;
  return new NextResponse(payload, { status: upstream.status, headers: responseHeaders });
}

export { proxy as DELETE, proxy as GET, proxy as PATCH, proxy as POST, proxy as PUT };
