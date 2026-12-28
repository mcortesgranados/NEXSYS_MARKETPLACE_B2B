/**
 * Decision del dialogo de conflicto (11 §5.4): los 409/412/422 no se esconden, abren un dialogo con la
 * accion siguiente. La accion se decide por `status` y `code` del ProblemDetail, nunca por el texto de
 * `detail`; el contenido (que hacer) lo pinta `ConflictDialog` con i18n.
 */

import type { ProblemDetail } from "@/lib/problem";

export type ConflictResolution = "reload" | "retry" | "retry-new-key" | "close";

/** Un conflicto es 409, 412 o 422: la operacion choca con el estado actual del recurso. */
export function isConflict(problem: ProblemDetail): boolean {
  return problem.status === 409 || problem.status === 412 || problem.status === 422;
}

/**
 * Accion siguiente recomendada:
 * - `retry`: la misma solicitud puede repetirse sin cambiar nada (clave en curso o version pisada);
 * - `retry-new-key`: la clave ya se uso con otro cuerpo; el reintento debe firmarse con clave nueva;
 * - `reload`: primero hay que releer el recurso (estado ilegal, vigencia vencida, precondicion, 404);
 * - `close`: no es un conflicto recuperable con reintento directo.
 */
export function resolveConflict(problem: ProblemDetail): ConflictResolution {
  switch (problem.code) {
    case "IDEMPOTENCY_KEY_REUSED":
      return "retry-new-key";
    case "IDEMPOTENCY_IN_PROGRESS":
    case "CONCURRENT_MODIFICATION":
      return "retry";
    case "ILLEGAL_STATE_TRANSITION":
    case "PRECONDITION_FAILED":
    case "QUOTE_NOT_ACCEPTED":
    case "QUOTE_EXPIRED":
    case "QUOTE_ALREADY_CONVERTED":
    case "NOT_FOUND":
      return "reload";
    default:
      return isConflict(problem) ? "reload" : "close";
  }
}
