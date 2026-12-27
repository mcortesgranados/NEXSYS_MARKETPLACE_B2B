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
