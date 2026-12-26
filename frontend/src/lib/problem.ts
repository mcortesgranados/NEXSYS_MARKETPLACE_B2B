/**
 * ProblemDetail RFC 9457 tal como lo emite el backend (WF-02): `code`, `correlationId`, `errors[]`,
 * `retryAfter`. El portal decide por `code`, nunca por el texto de `detail` (11 §3), y muestra la
 * referencia al usuario para que soporte encuentre la traza.
 */

export type FieldError = { field: string; message: string };

export type ProblemDetail = {
  type?: string;
  title: string;
  status: number;
  detail?: string;
  instance?: string;
  code: string;
  correlationId?: string;
  retryAfter?: number;
  errors?: FieldError[];
};

const FALLBACK_CODE = "INTERNAL_ERROR";

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

/** Construye un ProblemDetail tolerante desde un cuerpo desconocido y el status HTTP. */
export function parseProblem(status: number, body: unknown): ProblemDetail {
  const source = isRecord(body) ? body : {};
  const code = typeof source.code === "string" && source.code.length > 0 ? source.code : FALLBACK_CODE;
  const title = typeof source.title === "string" ? source.title : `HTTP ${status}`;
  const problem: ProblemDetail = { title, status, code };
  if (typeof source.type === "string") {
    problem.type = source.type;
  }
  if (typeof source.detail === "string") {
    problem.detail = source.detail;
  }
  if (typeof source.instance === "string") {
    problem.instance = source.instance;
  }
  if (typeof source.correlationId === "string") {
    problem.correlationId = source.correlationId;
  }
  if (typeof source.retryAfter === "number") {
    problem.retryAfter = source.retryAfter;
  }
  if (Array.isArray(source.errors)) {
    problem.errors = source.errors
      .filter(isRecord)
      .map((item) => ({
        field: typeof item.field === "string" ? item.field : "?",
        message: typeof item.message === "string" ? item.message : ""
      }));
  }
  return problem;
}

/** Error de API con el ProblemDetail completo; `retryAfterSeconds` guarda la cabecera Retry-After. */
export class ProblemError extends Error {
  readonly problem: ProblemDetail;
  readonly status: number;

  constructor(problem: ProblemDetail, status: number, retryAfterSeconds?: number) {
    super(problem.detail ?? problem.code);
    this.name = "ProblemError";
    this.problem = problem;
    this.status = status;
    if (retryAfterSeconds && retryAfterSeconds > 0 && problem.retryAfter === undefined) {
      this.problem = { ...problem, retryAfter: retryAfterSeconds };
    }
  }

  get code(): string {
    return this.problem.code;
  }

  get correlationId(): string | undefined {
    return this.problem.correlationId;
  }
}

export function isProblemError(value: unknown): value is ProblemError {
  return value instanceof ProblemError;
}
