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
