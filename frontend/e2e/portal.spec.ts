import { expect, test } from "@playwright/test";

import { PARTNER_ID, SKU_ID, SKU_NAME, login } from "./support";

/**
 * Flujo feliz del portal (gate G9): login -> catalogo -> precio -> carrito -> cotizacion ->
 * aprobacion -> envio -> aceptacion -> orden -> factura -> pago. Todo por la interfaz, contra el
 * backend simulado de `e2e/stub-backend.mjs`.
 */
test("flujo feliz: login, catalogo, precio, carrito, cotizacion, aprobacion, orden, factura y pago", async ({
  page
}) => {
  await login(page, "manuela", "ADMIN");

  // Inicio: accesos por rol (ADMIN ve las cinco secciones en el contenido principal).
  const main = page.locator("main");
  await expect(main.getByRole("link", { name: "Catálogo" })).toBeVisible();
  await expect(main.getByRole("link", { name: "Facturas" })).toBeVisible();

  // Catalogo: busqueda por texto sobre el partner y ficha de SKU.
  await page.goto(`/catalog?partnerId=${PARTNER_ID}`);
  await page.getByLabel("Buscar en el catálogo").fill("portatil");
  await page.getByRole("button", { name: "Buscar" }).click();
  await expect(page.getByTestId("eligible-count")).toContainText("1");
  await page.getByRole("link", { name: SKU_NAME }).click();
  await expect(page).toHaveURL(new RegExp(`/catalog/${SKU_ID}`, "u"));

  // Ficha: el precio se pide al API y se muestra tal cual (sin recalcular en el cliente).
  await page.getByRole("button", { name: "Calcular precio" }).click();
  await expect(page.getByTestId("final-price")).toHaveAttribute("value", "900.00");
  await expect(page.getByTestId("discount-total")).toBeVisible();
  await expect(page.getByTestId("approval-required")).toHaveCount(0);

  // Carrito: crear, agregar linea y crear la cotizacion.
  await page.goto(`/cart?partnerId=${PARTNER_ID}`);
  await page.getByRole("button", { name: "Crear carrito" }).click();
  await expect(page.getByTestId("cart-status")).toHaveText("OPEN");
  await page.locator("#cart-sku").fill(SKU_ID);
  await page.getByRole("button", { name: "Agregar" }).click();
  await expect(page.getByTestId("cart-line")).toHaveCount(1);
  await page.getByRole("button", { name: "Crear cotización" }).click();
  await expect(page).toHaveURL(/\/quotes\/[0-9a-f-]{36}$/u);
  await expect(page.getByTestId("quote-state")).toHaveText("DRAFT");

  // Cotizacion: aprobacion del descuento y envio al partner (ADMIN puede vender y aprobar).
  await page.getByRole("button", { name: "Enviar a aprobación" }).click();
  await expect(page.getByTestId("quote-state")).toHaveText("PENDING_APPROVAL");
  await page.getByRole("button", { name: "Aprobar" }).click();
  await expect(page.getByTestId("quote-state")).toHaveText("APPROVED");
  await page.getByRole("button", { name: "Enviar al partner" }).click();
  await expect(page.getByTestId("quote-state")).toHaveText("SENT");
  await page.getByRole("button", { name: "Aceptar" }).click();
  await expect(page.getByTestId("quote-state")).toHaveText("ACCEPTED");
  await expect(page.getByTestId("transitions").locator("li")).toHaveCount(5);

  // Orden: doble clic en «Crear orden» -> una sola orden (misma Idempotency-Key) y detalle abierto.
  const quoteId = page.url().split("/").pop() ?? "";
  await page.getByRole("button", { name: "Crear orden" }).dblclick();
  await expect(page).toHaveURL(/\/orders\/[0-9a-f-]{36}$/u);
  await expect(page.getByTestId("order-state")).toHaveText("PENDING_VALIDATION");
  const countResponse = await page.request.get(
    `http://127.0.0.1:4010/api/v1/_e2e/state?quoteId=${encodeURIComponent(quoteId)}`
  );
  expect(countResponse.ok()).toBeTruthy();
  const state = (await countResponse.json()) as { orders: number };
  expect(state.orders).toBe(1);

  // Confirmar la orden: pasa a CONFIRMED y el stub emite la factura del pedido.
  await page.getByRole("button", { name: "Confirmar orden" }).click();
  await expect(page.getByTestId("order-state")).toHaveText("CONFIRMED");

  // Facturas: la nueva aparece en el listado y abre el detalle.
  await page.goto("/invoices");
  await expect(page.getByTestId("invoice-number").first()).toContainText("INV-2026-");
  await page.getByRole("link", { name: "Abrir" }).first().click();
  await expect(page.getByTestId("invoice-state")).toHaveText("ISSUED");
  await expect(page.getByTestId("invoice-outstanding")).toBeVisible();

  // Pago parcial con Idempotency-Key generada por el portal.
  await page.locator("#payment-reference").fill("TRX-E2E-001");
  await page.locator("#payment-amount").fill("100");
  await page.getByRole("button", { name: "Registrar pago" }).click();
  await expect(page.getByTestId("invoice-state")).toHaveText("PARTIALLY_PAID");
  await expect(page.getByTestId("invoice-payments").locator("tbody tr")).toHaveCount(1);

  // Nota credito por el saldo restante: la factura queda acreditada.
  await page.locator("#credit-reason").fill("Ajuste de precio");
  await page.locator("#credit-amount").fill("800");
  await page.getByRole("button", { name: "Emitir nota crédito" }).click();
  await expect(page.getByTestId("invoice-state")).toHaveText("CREDITED");
  await expect(page.getByTestId("invoice-credit-notes").locator("tbody tr")).toHaveCount(1);
});
