import { NextResponse, type NextRequest } from "next/server";
import { z } from "zod";
import {
  SESSION_COOKIE,
  SESSION_MAX_SECONDS,
  computeExpiresAt,
  cookieOptions,
  serializeSession
} from "@/lib/auth/session";
import { API_BASE_URL, authMode } from "@/lib/config";

export const dynamic = "force-dynamic";

const localLoginSchema = z.object({
  tenantId: z.uuid(),
  subject: z.string().min(1).max(200),
  roles: z.array(z.string().min(1).max(64)).max(10).optional()
});

const tokenSchema = z.object({
  accessToken: z.string().min(10),
  expiresInSeconds: z.number().int().positive()
});

function problem(status: number, code: string, title: string): NextResponse {
  return NextResponse.json(
    { title, status, code, correlationId: crypto.randomUUID() },
    { status, headers: { "content-type": "application/problem+json" } }
  );
}

/**
 * Acceso local de demostracion (solo con NEXSYS_AUTH_MODE=local): pide un token al emisor de pruebas
 * del backend (`POST /api/v1/auth/local-token`, WF-12) y lo guarda en la cookie httpOnly. El
 * navegador nunca ve el JWT. En produccion (modo oidc) responde 404.
 */
export async function POST(request: NextRequest) {
  if (authMode() !== "local") {
    return problem(404, "NOT_FOUND", "El acceso local esta deshabilitado");
  }
  const body: unknown = await request.json().catch(() => null);
  const parsed = localLoginSchema.safeParse(body);
  if (!parsed.success) {
    return problem(400, "VALIDATION_FAILED", "Solicitud de acceso local invalida");
  }
  let upstream: Response;
  try {
    upstream = await fetch(`${API_BASE_URL}/api/v1/auth/local-token`, {
      method: "POST",
      headers: { "content-type": "application/json", accept: "application/json" },
      body: JSON.stringify({
        subject: parsed.data.subject,
        tenantId: parsed.data.tenantId,
        roles: parsed.data.roles ?? []
      }),
      cache: "no-store"
    });
  } catch {
    return problem(503, "INTERNAL_ERROR", "No se pudo contactar el backend");
  }
  if (!upstream.ok) {
    const upstreamBody = (await upstream.json().catch(() => null)) as Record<string, unknown> | null;
    const code = typeof upstreamBody?.code === "string" ? upstreamBody.code : "UNAUTHENTICATED";
    const correlationId =
      typeof upstreamBody?.correlationId === "string" ? upstreamBody.correlationId : crypto.randomUUID();
    const title = typeof upstreamBody?.title === "string" ? upstreamBody.title : `HTTP ${upstream.status}`;
    return NextResponse.json(
      { title, status: upstream.status, code, detail: upstreamBody?.detail, correlationId },
      { status: upstream.status, headers: { "content-type": "application/problem+json" } }
    );
  }
  const token = tokenSchema.parse(await upstream.json());
  const response = NextResponse.json({ ok: true });
  response.cookies.set(
    SESSION_COOKIE,
    serializeSession({ accessToken: token.accessToken, expiresAt: computeExpiresAt(token.expiresInSeconds) }),
    cookieOptions(SESSION_MAX_SECONDS)
  );
  return response;
}
