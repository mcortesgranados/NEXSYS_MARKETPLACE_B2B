import { problemKey, t, type Locale } from "@/lib/i18n";
import type { ProblemDetail } from "@/lib/problem";

/**
 * Muestra un ProblemDetail tal cual lo define el contrato (11 §4): mensaje traducido por `code`
 * (nunca por el texto de `detail`), `code` y `correlationId` para soporte. Accesible: role="alert".
 */
export function ProblemAlert({ problem, locale }: { problem: ProblemDetail; locale: Locale }) {
  const message = t(locale, problemKey(problem.code), { retryAfter: problem.retryAfter ?? 0 });
  return (
    <div
      role="alert"
      className="rounded-lg border border-red-200 bg-red-50 p-4 text-sm text-red-900"
      data-problem-code={problem.code}
    >
      <p className="font-semibold">{t(locale, "problem.title")}</p>
      <p className="mt-1">{message}</p>
      <dl className="mt-3 grid grid-cols-[auto_1fr] gap-x-3 gap-y-1 text-xs">
        <dt className="font-medium">{t(locale, "problem.code")}</dt>
        <dd>
          <code>{problem.code}</code>
        </dd>
        {problem.correlationId ? (
          <>
            <dt className="font-medium">{t(locale, "problem.correlationId")}</dt>
            <dd>
              <code data-testid="correlation-id">{problem.correlationId}</code>
            </dd>
          </>
        ) : null}
      </dl>
    </div>
  );
}
