"use client";

import { useEffect, useRef } from "react";
import { problemKey, t, type I18nKey, type Locale } from "@/lib/i18n";
import { resolveConflict } from "@/lib/orders/conflict";
import type { ProblemDetail } from "@/lib/problem";

/** Textos opcionales para reutilizar el dialogo en otros recursos (p. ej. facturas, FE-06). */
export type ConflictLabels = {
  title?: I18nKey;
  reload?: I18nKey;
  retry?: I18nKey;
  nextReload?: I18nKey;
  nextRetry?: I18nKey;
  nextNewKey?: I18nKey;
};

type Props = {
  problem: ProblemDetail;
  locale: Locale;
  onReload?: () => void;
  onRetry?: () => void;
  onRetryNewKey?: () => void;
  onClose: () => void;
  labels?: ConflictLabels;
};

/**
 * Dialogo de conflicto para 409/412/422 (11 §5.4). Muestra el `code` traducido, `correlationId` y la
 * accion siguiente que recomienda `resolveConflict`: recargar el recurso, reintentar con la misma
 * Idempotency-Key o reintentar con una clave nueva si la solicitud cambio. Accesible: role="dialog",
 * aria-modal, titulo asociado por aria-labelledby y foco inicial en la accion principal.
 */
export function ConflictDialog({ problem, locale, onReload, onRetry, onRetryNewKey, onClose, labels }: Props) {
  const dialogRef = useRef<HTMLDivElement>(null);
  const resolution = resolveConflict(problem);
  const primaryAction =
    resolution === "reload" ? onReload : resolution === "retry" ? onRetry : resolution === "retry-new-key" ? onRetryNewKey : undefined;
  const guideKey =
    resolution === "retry"
      ? (labels?.nextRetry ?? "order.nextRetry")
      : resolution === "retry-new-key"
        ? (labels?.nextNewKey ?? "order.nextNewKey")
        : resolution === "reload" && primaryAction
          ? (labels?.nextReload ?? "order.nextReload")
          : null;
  const titleKey = labels?.title ?? "order.conflictTitle";
  const actionKey =
    resolution === "reload" ? (labels?.reload ?? "order.conflictReload") : (labels?.retry ?? "order.conflictRetry");

  useEffect(() => {
    dialogRef.current?.querySelector<HTMLButtonElement>("button")?.focus();
  }, [problem]);

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/40 p-4">
      <div
        ref={dialogRef}
        role="dialog"
        aria-modal="true"
        aria-labelledby="conflict-dialog-title"
        className="w-full max-w-md rounded-lg bg-white p-5 shadow-lg"
      >
        <h2 id="conflict-dialog-title" className="text-lg font-semibold">
          {t(locale, titleKey)}
        </h2>
        <p className="mt-2 text-sm">{t(locale, problemKey(problem.code), { retryAfter: problem.retryAfter ?? 0 })}</p>
        {guideKey ? <p className="mt-1 text-sm text-slate-600">{t(locale, guideKey)}</p> : null}
        <dl className="mt-3 grid grid-cols-[auto_1fr] gap-x-3 gap-y-1 text-xs">
          <dt className="font-medium">{t(locale, "problem.code")}</dt>
          <dd>
            <code>{problem.code}</code>
          </dd>
          {problem.correlationId ? (
            <>
              <dt className="font-medium">{t(locale, "problem.correlationId")}</dt>
              <dd>
                <code>{problem.correlationId}</code>
              </dd>
            </>
          ) : null}
        </dl>
        <div className="mt-4 flex justify-end gap-2">
          {primaryAction ? (
            <button type="button" onClick={primaryAction} className="rounded bg-slate-900 px-3 py-1.5 text-sm text-white">
              {t(locale, actionKey)}
            </button>
          ) : null}
          <button type="button" onClick={onClose} className="rounded border px-3 py-1.5 text-sm">
            {t(locale, "order.conflictClose")}
          </button>
        </div>
      </div>
    </div>
  );
}
