/**
 * Contrato que el portal consume del API (FE-07). Una sola lista, usada por `contract.test.ts`
 * contra `docs/api/openapi.json` y por la revision de contrato: si una operacion se quita o se
 * renombra en el API, la prueba de contrato falla antes que el typecheck (que solo cubre los tipos
 * generados en `schema.d.ts`).
 */

export type HttpMethod = "GET" | "POST" | "DELETE";

export type PortalEndpoint = {
  method: HttpMethod;
  /** Ruta del API con los parametros entre llaves tal como la publica `docs/api/openapi.json`. */
  path: string;
  usedBy: string;
};

/** `POST /api/v1/auth/local-token` (emisor de pruebas, solo demo) queda fuera: no se publica en el OpenAPI. */
export const PORTAL_ENDPOINTS: readonly PortalEndpoint[] = [
  { method: "GET", path: "/api/v1/me", usedBy: "lib/api/me" },
  { method: "GET", path: "/api/v1/catalog/search", usedBy: "components/catalog/CatalogSearch y SkuDetail" },
  { method: "POST", path: "/api/v1/pricing/calculations", usedBy: "components/catalog/SkuDetail" },
  { method: "POST", path: "/api/v1/carts", usedBy: "components/cart/CartPanel" },
  { method: "POST", path: "/api/v1/carts/{id}/lines", usedBy: "components/cart/CartPanel" },
  { method: "DELETE", path: "/api/v1/carts/{id}/lines/{lineId}", usedBy: "components/cart/CartPanel" },
  { method: "POST", path: "/api/v1/carts/{id}/recalculate", usedBy: "components/cart/CartPanel" },
  { method: "POST", path: "/api/v1/quotes", usedBy: "components/cart/CartPanel" },
  { method: "GET", path: "/api/v1/quotes", usedBy: "components/quotes/QuoteList" },
  { method: "GET", path: "/api/v1/quotes/{id}", usedBy: "components/quotes/QuoteDetail" },
  { method: "GET", path: "/api/v1/quotes/{id}/transitions", usedBy: "components/quotes/QuoteDetail" },
  { method: "GET", path: "/api/v1/quotes/{id}/versions/{versionNumber}", usedBy: "components/quotes/QuoteDetail" },
  { method: "POST", path: "/api/v1/quotes/{id}/request-approval", usedBy: "components/quotes/QuoteDetail" },
  { method: "POST", path: "/api/v1/quotes/{id}/approve", usedBy: "components/quotes/QuoteDetail" },
  { method: "POST", path: "/api/v1/quotes/{id}/reject", usedBy: "components/quotes/QuoteDetail" },
  { method: "POST", path: "/api/v1/quotes/{id}/send", usedBy: "components/quotes/QuoteDetail" },
  { method: "POST", path: "/api/v1/quotes/{id}/accept", usedBy: "components/quotes/QuoteDetail" },
  { method: "POST", path: "/api/v1/quotes/{id}/cancel", usedBy: "components/quotes/QuoteDetail" },
  {
    method: "POST",
    path: "/api/v1/quotes/{id}/versions/{versionNumber}/convert",
    usedBy: "components/quotes/QuoteDetail"
  },
  { method: "GET", path: "/api/v1/orders", usedBy: "components/orders/OrderList" },
  { method: "GET", path: "/api/v1/orders/{id}", usedBy: "components/orders/OrderDetail" },
  { method: "POST", path: "/api/v1/orders/{id}/confirm", usedBy: "components/orders/OrderDetail" },
  { method: "POST", path: "/api/v1/orders/{id}/cancel", usedBy: "components/orders/OrderDetail" },
  { method: "GET", path: "/api/v1/invoices", usedBy: "components/invoices/InvoiceList" },
  { method: "GET", path: "/api/v1/invoices/{id}", usedBy: "components/invoices/InvoiceDetail" },
  { method: "POST", path: "/api/v1/invoices/{id}/payments", usedBy: "components/invoices/InvoiceDetail" },
  { method: "POST", path: "/api/v1/invoices/{id}/credit-notes", usedBy: "components/invoices/InvoiceDetail" }
];
