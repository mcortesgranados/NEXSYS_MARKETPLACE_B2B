import { expect, type APIRequestContext, type Page } from "@playwright/test";

/** Helpers compartidos por las especificaciones E2E (FE-07). */

export const STUB_URL = "http://127.0.0.1:4010";
export const TENANT_ID = "11111111-1111-4111-8111-111111111111";
export const PARTNER_ID = "22222222-2222-4222-8222-222222222222";
export const SKU_ID = "33333333-3333-4333-8333-333333333333";
export const SKU_NAME = "Portatil Nexsys Pro 14";

/** Acceso local de demostracion: rellena tenant, sujeto y roles y espera el inicio. */
export async function login(page: Page, subject: string, roles: string): Promise<void> {
  await page.goto("/login");
  await page.getByLabel("Tenant (UUID)").fill(TENANT_ID);
  await page.getByLabel("Sujeto del usuario").fill(subject);
  await page.getByLabel("Roles (separados por coma)").fill(roles);
  await page.getByRole("button", { name: "Entrar" }).click();
  await expect(page.getByRole("heading", { level: 1 })).toContainText("Hola");
}

export async function accessToken(request: APIRequestContext, roles: string[]): Promise<string> {
  const response = await request.post(`${STUB_URL}/api/v1/auth/local-token`, {
    data: { subject: "api-e2e", tenantId: TENANT_ID, roles }
  });
  expect(response.ok(), "el stub emite token local").toBeTruthy();
  const body = (await response.json()) as { accessToken: string };
  return body.accessToken;
}

/** Llamada directa al backend simulado con los roles indicados (prepara escenarios sin pasar por la UI). */
export async function api<T>(
  request: APIRequestContext,
  method: "GET" | "POST" | "DELETE",
  path: string,
  data?: unknown,
  roles: string[] = ["ADMIN"],
  headers: Record<string, string> = {}
): Promise<T> {
  const token = await accessToken(request, roles);
  const response = await request.fetch(`${STUB_URL}/api/v1${path}`, {
    method,
    headers: {
      authorization: `Bearer ${token}`,
      ...(data === undefined ? {} : { "content-type": "application/json" }),
      ...headers
    },
    ...(data === undefined ? {} : { data })
  });
  if (!response.ok()) {
    throw new Error(`${method} ${path} respondio ${response.status()}: ${await response.text()}`);
  }
  return (await response.json()) as T;
}

export type QuoteState = "DRAFT" | "PENDING_APPROVAL" | "APPROVED" | "SENT" | "ACCEPTED";

/** Crea una cotizacion por API y la deja en el estado pedido (siempre con un rol ADMIN). */
export async function createQuote(request: APIRequestContext, target: QuoteState): Promise<string> {
  const cart = await api<{ id: string }>(request, "POST", "/carts", { partnerId: PARTNER_ID, currency: "COP" });
  await api(request, "POST", `/carts/${cart.id}/lines`, { skuId: SKU_ID, quantity: 1 });
  const quote = await api<{ id: string; currentVersion: number }>(request, "POST", "/quotes", { cartId: cart.id });
  const steps: Array<{ state: QuoteState; action: string }> = [
    { state: "PENDING_APPROVAL", action: "request-approval" },
    { state: "APPROVED", action: "approve" },
    { state: "SENT", action: "send" },
    { state: "ACCEPTED", action: "accept" }
  ];
  let current: QuoteState = "DRAFT";
  const version = quote.currentVersion;
  for (const step of steps) {
    if (current === target) {
      break;
    }
    await api(request, "POST", `/quotes/${quote.id}/${step.action}`, undefined, ["ADMIN"], {
      "If-Match": `"${version}"`
    });
    current = step.state;
  }
  return quote.id;
}

/** Crea una orden PENDING_VALIDATION por API (cotizacion aceptada + convert con Idempotency-Key). */
export async function createOrder(request: APIRequestContext): Promise<{ orderId: string; quoteId: string }> {
  const quoteId = await createQuote(request, "ACCEPTED");
  const order = await api<{ id: string }>(
    request,
    "POST",
    `/quotes/${quoteId}/versions/1/convert`,
    undefined,
    ["ADMIN"],
    { "Idempotency-Key": crypto.randomUUID() }
  );
  return { orderId: order.id, quoteId };
}
