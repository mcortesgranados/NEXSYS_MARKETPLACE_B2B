import { http, HttpResponse } from "msw";
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, describe, expect, it } from "vitest";
import { fetchApi } from "@/lib/api/client";
import type { Fetcher } from "@/lib/auth/oidc";
import { ProblemError } from "@/lib/problem";

const server = setupServer();

/** El navegador resuelve `/api/bff/...` contra el origen del portal; en Node hay que darselo. */
const browserLike: Fetcher = (input, init) => fetch(new URL(input, "http://portal.test"), init);

beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => server.resetHandlers());
afterAll(() => server.close());

describe("cliente API del portal (BFF-lite + ProblemDetail)", () => {
  it("llama a /api/bff con accept JSON y devuelve el cuerpo", async () => {
    let seenAccept: string | null = null;
    server.use(
      http.get("http://portal.test/api/bff/me", ({ request }) => {
        seenAccept = request.headers.get("accept");
        return HttpResponse.json({ userId: "u-1", tenantId: "t-1", roles: ["ADMIN"], permissions: [] });
      })
    );

    const me = await fetchApi<{ userId: string }>("/me", {}, browserLike);

    expect(me.userId).toBe("u-1");
    expect(seenAccept).toBe("application/json");
  });

  it("convierte un 403 del API en ProblemError con code y correlationId", async () => {
    server.use(
      http.get("http://portal.test/api/bff/orders/1", () =>
        HttpResponse.json(
          { title: "Accion no autorizada", status: 403, code: "NOT_AUTHORIZED", correlationId: "corr-1" },
          { status: 403, headers: { "content-type": "application/problem+json" } }
        )
      )
    );

    const error = await fetchApi("/orders/1", {}, browserLike).catch((thrown: unknown) => thrown);

    expect(error).toBeInstanceOf(ProblemError);
    expect((error as ProblemError).code).toBe("NOT_AUTHORIZED");
    expect((error as ProblemError).correlationId).toBe("corr-1");
    expect((error as ProblemError).status).toBe(403);
  });

  it("reenvia Idempotency-Key y lee Retry-After en un 429", async () => {
    let seenKey: string | null = null;
    server.use(
      http.post("http://portal.test/api/bff/orders", ({ request }) => {
        seenKey = request.headers.get("idempotency-key");
        return HttpResponse.json(
          { title: "Demasiadas solicitudes", status: 429, code: "TOO_MANY_REQUESTS" },
          { status: 429, headers: { "content-type": "application/problem+json", "retry-after": "2" } }
        );
      })
    );

    const error = await fetchApi("/orders", { method: "POST", headers: { "idempotency-key": "k-1" }, body: "{}" }, browserLike).catch(
      (thrown: unknown) => thrown
    );

    expect(seenKey).toBe("k-1");
    expect((error as ProblemError).problem.retryAfter).toBe(2);
    expect((error as ProblemError).code).toBe("TOO_MANY_REQUESTS");
  });

  it("devuelve undefined en un 204 sin cuerpo", async () => {
    server.use(http.delete("http://portal.test/api/bff/api-credentials/c-1", () => new HttpResponse(null, { status: 204 })));

    await expect(fetchApi<void>("/api-credentials/c-1", { method: "DELETE" }, browserLike)).resolves.toBeUndefined();
  });
});
