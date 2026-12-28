import { expect, test } from "@playwright/test";

import { STUB_URL, accessToken, api, createOrder, createQuote, login } from "./support";

/**
 * FE-07: matriz rol x accion y flujos de error del portal (gate G9). La UI oculta lo que el rol no
 * puede usar; el backend decide (403) y los conflictos 409/412/422 abren `ConflictDialog` con su
 * `code` y su `correlationId`.
 */

const MATRIX: ReadonlyArray<{ roles: string; sections: string[] }> = [
  { roles: "ADMIN", sections: ["Catálogo", "Cotizaciones", "Órdenes", "Facturas", "Administración"] },
  { roles: "SALES_MANAGER", sections: ["Catálogo", "Cotizaciones", "Órdenes", "Facturas"] },
  { roles: "SALES", sections: ["Catálogo", "Cotizaciones", "Órdenes", "Facturas"] },
  { roles: "FINANCE", sections: ["Catálogo", "Órdenes", "Facturas"] },
  { roles: "RESELLER", sections: ["Catálogo", "Cotizaciones", "Órdenes", "Facturas"] },
  { roles: "VIEWER", sections: ["Catálogo", "Cotizaciones", "Facturas"] },
  { roles: "PLATFORM_ADMIN", sections: ["Catálogo"] }
];

test.describe("matriz rol × acción: navegación por rol", () => {
  for (const row of MATRIX) {
    test(`${row.roles} ve solo sus secciones`, async ({ page }) => {
      await login(page, `user-${row.roles.toLowerCase()}`, row.roles);

      await expect(page.locator("main ul li a")).toHaveText(row.sections);
    });
  }
});

test("SALES ve la cotización pendiente pero no los botones de aprobar ni rechazar; el API responde 403", async ({
  page,
  request
}) => {
  const quoteId = await createQuote(request, "PENDING_APPROVAL");
  await login(page, "vendedora", "SALES");

  await page.goto(`/quotes/${quoteId}`);
  await expect(page.getByTestId("quote-state")).toHaveText("PENDING_APPROVAL");
  await expect(page.getByRole("button", { name: "Aprobar" })).toHaveCount(0);
  await expect(page.getByRole("button", { name: "Rechazar" })).toHaveCount(0);
  await expect(page.getByText("Solo ADMIN o SALES_MANAGER pueden aprobar o rechazar.").first()).toBeVisible();

  // El backend decide: el mismo intento por API con rol SALES responde 403 NOT_AUTHORIZED.
  const token = await accessToken(request, ["SALES"]);
  const denied = await request.post(`${STUB_URL}/api/v1/quotes/${quoteId}/approve`, {
    headers: { authorization: `Bearer ${token}`, "if-match": '"1"' }
  });
  expect(denied.status()).toBe(403);
  expect(((await denied.json()) as { code: string }).code).toBe("NOT_AUTHORIZED");
});

test("ADMIN sí ve aprobar y rechazar sobre la misma cotización pendiente", async ({ page, request }) => {
  const quoteId = await createQuote(request, "PENDING_APPROVAL");
  await login(page, "manuela", "ADMIN");

  await page.goto(`/quotes/${quoteId}`);
  await expect(page.getByTestId("quote-state")).toHaveText("PENDING_APPROVAL");
  await expect(page.getByRole("button", { name: "Aprobar" })).toBeVisible();
  await expect(page.getByRole("button", { name: "Rechazar" })).toBeVisible();
});

test("VIEWER en facturas recibe 403 NOT_AUTHORIZED con code y correlationId", async ({ page }) => {
  await login(page, "observador", "VIEWER");

  await page.goto("/invoices");

  await expect(page.locator('[data-problem-code="NOT_AUTHORIZED"]')).toBeVisible();
  await expect(page.getByTestId("correlation-id")).not.toBeEmpty();
});

test("409 ILLEGAL_STATE_TRANSITION al confirmar una orden que otro canceló: diálogo con recarga", async ({
  page,
  request
}) => {
  const { orderId } = await createOrder(request);
  await login(page, "manuela", "ADMIN");
  await page.goto(`/orders/${orderId}`);
  await expect(page.getByTestId("order-state")).toHaveText("PENDING_VALIDATION");

  // Otro actor cancela la orden mientras la pantalla sigue mostrando PENDING_VALIDATION.
  await api(request, "POST", `/_e2e/orders/${orderId}/force-status`, { status: "CANCELLED" });
  await page.getByRole("button", { name: "Confirmar orden" }).click();

  const dialog = page.getByRole("dialog");
  await expect(dialog).toBeVisible();
  await expect(dialog).toContainText("ILLEGAL_STATE_TRANSITION");
  await expect(dialog.locator("dd code").nth(1)).not.toBeEmpty();
  await dialog.getByRole("button", { name: "Recargar" }).click();
  await expect(page.getByRole("dialog")).toHaveCount(0);
  await expect(page.getByTestId("order-state")).toHaveText("CANCELLED");
});

test("412 PRECONDITION_FAILED al actuar sobre una versión pisada de la cotización; recargar y reintentar procede", async ({
  page,
  request
}) => {
  const quoteId = await createQuote(request, "DRAFT");
  await login(page, "manuela", "ADMIN");
  await page.goto(`/quotes/${quoteId}`);
  await expect(page.getByTestId("quote-state")).toHaveText("DRAFT");
  await expect(page.getByTestId("quote-version")).toHaveText("1");

  // Otra sesion genera una version nueva: el If-Match de la pantalla queda obsoleto.
  await api(request, "POST", `/_e2e/quotes/${quoteId}/bump-version`, {});
  await page.getByRole("button", { name: "Enviar a aprobación" }).click();

  // La cotizacion muestra el ProblemAlert con su code y su correlationId (no abre dialogo: no hay reintento directo).
  await expect(page.locator('[data-problem-code="PRECONDITION_FAILED"]')).toBeVisible();
  await expect(page.getByTestId("correlation-id")).not.toBeEmpty();
  await expect(page.getByTestId("quote-state")).toHaveText("DRAFT");

  // Recargar trae la version vigente y la accion vuelve a proceder con el If-Match correcto.
  await page.reload();
  await expect(page.getByTestId("quote-version")).toHaveText("2");
  await page.getByRole("button", { name: "Enviar a aprobación" }).click();
  await expect(page.getByTestId("quote-state")).toHaveText("PENDING_APPROVAL");
});

test("422 OVERPAYMENT al registrar un pago mayor que el saldo de la factura", async ({ page, request }) => {
  const { orderId } = await createOrder(request);
  await api(request, "POST", `/orders/${orderId}/confirm`);
  const invoices = await api<Array<{ id: string }>>(request, "GET", "/invoices");
  const invoiceId = invoices[0]?.id;
  expect(invoiceId).toBeTruthy();

  await login(page, "manuela", "ADMIN");
  await page.goto(`/invoices/${invoiceId}`);
  await expect(page.getByTestId("invoice-state")).toHaveText("ISSUED");

  await page.locator("#payment-reference").fill("TRX-EXCESO");
  await page.locator("#payment-amount").fill("5000");
  await page.getByRole("button", { name: "Registrar pago" }).click();

  const dialog = page.getByRole("dialog");
  await expect(dialog).toBeVisible();
  await expect(dialog).toContainText("OVERPAYMENT");
  await dialog.getByRole("button", { name: "Cerrar" }).click();
  await expect(page.getByRole("dialog")).toHaveCount(0);
  await expect(page.getByTestId("invoice-state")).toHaveText("ISSUED");
});
