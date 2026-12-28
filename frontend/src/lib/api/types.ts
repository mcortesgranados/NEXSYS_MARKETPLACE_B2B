/**
 * Alias de tipos del contrato. `schema.d.ts` se genera desde `docs/api/openapi.json`
 * (`npm run api:types`); si el contrato cambia sin regenerar, el typecheck falla (11 §8).
 */

import type { components } from "./schema";

export type MeResponse = components["schemas"]["MeResponse"];
export type ProblemDetailBody = components["schemas"]["ProblemDetail"];
export type OrderResponse = components["schemas"]["OrderResponse"];
export type AuditVerificationResponse = components["schemas"]["AuditVerificationResponse"];
export type AccessPolicyResponse = components["schemas"]["AccessPolicyResponse"];

export type CatalogSearchResponse = components["schemas"]["CatalogSearchResponse"];
export type CatalogSearchItemResponse = components["schemas"]["CatalogSearchItemResponse"];
export type PriceCalculationRequest = components["schemas"]["PriceCalculationRequest"];
export type PriceCalculationResponse = components["schemas"]["PriceCalculationResponse"];
/** Un paso del desglose de 7 pasos que devuelve `POST /pricing/calculations` (el contrato lo tipa como JSON generico). */
export type PricingStep = {
  step?: number;
  code?: string;
  label?: string;
  base?: string;
  rate?: string;
  result?: string;
  detail?: string;
};

export type CreateCartRequest = components["schemas"]["CreateCartRequest"];
export type CartResponse = components["schemas"]["CartResponse"];
export type CartLineResponse = components["schemas"]["CartLineResponse"];
export type AddCartLineRequest = components["schemas"]["AddCartLineRequest"];
export type QuoteSummaryResponse = components["schemas"]["QuoteSummaryResponse"];
export type QuotePageResponse = components["schemas"]["QuotePageResponse"];
export type QuoteResponse = components["schemas"]["QuoteResponse"];
export type QuoteLineResponse = components["schemas"]["QuoteLineResponse"];
export type QuoteTransitionResponse = components["schemas"]["QuoteTransitionResponse"];
export type QuoteDecisionRequest = components["schemas"]["QuoteDecisionRequest"];
export type OrderSummaryResponse = components["schemas"]["OrderSummaryResponse"];
export type InvoiceSummaryResponse = components["schemas"]["InvoiceSummaryResponse"];
export type InvoiceResponse = components["schemas"]["InvoiceResponse"];
export type InvoiceLineResponse = components["schemas"]["InvoiceLineResponse"];
export type CreditNoteResponse = components["schemas"]["CreditNoteResponse"];
export type PaymentResponse = components["schemas"]["PaymentResponse"];
export type OrderPageResponse = components["schemas"]["OrderPageResponse"];
export type OrderLineResponse = components["schemas"]["OrderLineResponse"];
export type OrderStatusHistoryResponse = components["schemas"]["OrderStatusHistoryResponse"];
