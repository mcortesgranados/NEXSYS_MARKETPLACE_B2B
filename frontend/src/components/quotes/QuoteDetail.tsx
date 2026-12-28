"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useRef, useState, type FormEvent } from "react";
import { ConflictDialog } from "@/components/orders/ConflictDialog";
import { ProblemAlert } from "@/components/ProblemAlert";
import { fetchApi } from "@/lib/api/client";
import type { OrderResponse, QuoteResponse, QuoteTransitionResponse } from "@/lib/api/types";
import { formatMoney, formatPercentLabel, formatValidUntil } from "@/lib/catalog/format";
import { t, type Locale } from "@/lib/i18n";
import { isConflict } from "@/lib/orders/conflict";
import { isProblemError, type ProblemDetail } from "@/lib/problem";

const FALLBACK: ProblemDetail = { title: "Error", status: 500, code: "INTERNAL_ERROR" };
const SELLERS = ["ADMIN", "SALES_MANAGER", "SALES", "RESELLER"];
const APPROVERS = ["ADMIN", "SALES_MANAGER"];
const SENDING = ["ADMIN", "SALES_MANAGER", "SALES"];

type Action = "request-approval" | "approve" | "reject" | "send" | "accept" | "cancel" | "convert";

type Props = { locale: Locale; quoteId: string; roles: readonly string[] };

/** Detalle de cotizacion (FE-04): versiones inmutables, historial de estados y acciones segun rol/estado. */
export function QuoteDetail({ locale, quoteId, roles }: Props) {
  const upper = roles.map((role) => role.trim().toUpperCase());
  const canSell = SELLERS.some((role) => upper.includes(role));
  const canApprove = APPROVERS.some((role) => upper.includes(role));
  const canSend = SENDING.some((role) => upper.includes(role));

  const [quote, setQuote] = useState<QuoteResponse | null>(null);
  const [viewed, setViewed] = useState<QuoteResponse | null>(null);
  const [transitions, setTransitions] = useState<QuoteTransitionResponse[]>([]);
  const [problem, setProblem] = useState<ProblemDetail | null>(null);
  const [busy, setBusy] = useState(false);
  const [loaded, setLoaded] = useState(false);
  const [reason, setReason] = useState("");
  const [conflict, setConflict] = useState<ProblemDetail | null>(null);
  const router = useRouter();
  // FE-05: la clave se genera al iniciar la intencion de crear la orden y se reutiliza en los
  // reintentos; solo se descarta al crear con exito o si el API responde IDEMPOTENCY_KEY_REUSED.
  const idempotencyKey = useRef<string | null>(null);

  useEffect(() => {
    let active = true;
    Promise.all([fetchApi<QuoteResponse>(`/quotes/${quoteId}`), fetchApi<QuoteTransitionResponse[]>(`/quotes/${quoteId}/transitions`)])
      .then(([current, history]) => {
        if (active) {
          setQuote(current);
          setTransitions(history);
        }
      })
      .catch((error: unknown) => {
        if (active) {
          setProblem(isProblemError(error) ? error.problem : FALLBACK);
        }
      })
      .finally(() => {
        if (active) {
          setLoaded(true);
        }
      });
    return () => {
      active = false;
    };
  }, [quoteId]);

  async function viewVersion(versionNumber: number) {
    setBusy(true);
    setProblem(null);
    try {
      setViewed(await fetchApi<QuoteResponse>(`/quotes/${quoteId}/versions/${versionNumber}`));
    } catch (error: unknown) {
      setProblem(isProblemError(error) ? error.problem : FALLBACK);
    } finally {
      setBusy(false);
    }
  }

  async function reloadQuote() {
    setConflict(null);
    setBusy(true);
    try {
      const [current, history] = await Promise.all([
        fetchApi<QuoteResponse>(`/quotes/${quoteId}`),
        fetchApi<QuoteTransitionResponse[]>(`/quotes/${quoteId}/transitions`)
      ]);
      setQuote(current);
      setViewed(null);
      setTransitions(history);
      setProblem(null);
    } catch (error: unknown) {
      setProblem(isProblemError(error) ? error.problem : FALLBACK);
    } finally {
      setBusy(false);
    }
  }

  async function convert() {
    if (busy || !quote) {
      return;
    }
    setBusy(true);
    setProblem(null);
    if (!idempotencyKey.current) {
      idempotencyKey.current = crypto.randomUUID();
    }
    try {
      const order = await fetchApi<OrderResponse>(`/quotes/${quoteId}/versions/${quote.currentVersion ?? 1}/convert`, {
        method: "POST",
        headers: { "Idempotency-Key": idempotencyKey.current }
      });
      idempotencyKey.current = null;
      router.push(`/orders/${order.id}`);
    } catch (error: unknown) {
      const detail = isProblemError(error) ? error.problem : FALLBACK;
      if (detail.code === "IDEMPOTENCY_KEY_REUSED") {
        idempotencyKey.current = null;
      }
      setProblem(detail);
      if (isConflict(detail)) {
        setConflict(detail);
      }
    } finally {
      setBusy(false);
    }
  }

  async function act(action: Action, event?: FormEvent) {
    event?.preventDefault();
    if (action === "convert") {
      await convert();
      return;
    }
    if (busy || !quote) {
      return;
    }
    setBusy(true);
    setProblem(null);
    const needsReason = action === "reject" || action === "cancel";
    try {
      const headers: Record<string, string> = { "If-Match": `"${quote.versionNumber}"` };
      const init: RequestInit = { method: "POST", headers };
      if (needsReason || (action === "approve" && reason.trim())) {
        headers["content-type"] = "application/json";
        init.body = JSON.stringify({ reason: reason.trim() || undefined });
      }
      const next = await fetchApi<QuoteResponse>(`/quotes/${quoteId}/${action}`, init);
      setQuote(next);
      setViewed(null);
      setReason("");
      const history = await fetchApi<QuoteTransitionResponse[]>(`/quotes/${quoteId}/transitions`);
      setTransitions(history);
    } catch (error: unknown) {
      setProblem(isProblemError(error) ? error.problem : FALLBACK);
    } finally {
      setBusy(false);
    }
  }

  if (!loaded) {
    return <p role="status">{t(locale, "quote.loadingOne")}</p>;
  }
  if (!quote) {
    return problem ? <ProblemAlert problem={problem} locale={locale} /> : null;
  }

  const status = quote.status ?? "";
  const currency = quote.currency ?? "COP";
  const shown = viewed ?? quote;
  const actions: Action[] = [];
  if (status === "DRAFT" && canSell) {
    actions.push("request-approval", "cancel");
  } else if (status === "PENDING_APPROVAL") {
    if (canApprove) {
      actions.push("approve", "reject");
    }
    if (canSell) {
      actions.push("cancel");
    }
  } else if (status === "APPROVED") {
    if (canSend) {
      actions.push("send");
    }
    if (canSell) {
      actions.push("cancel");
    }
  } else if (status === "SENT" && canSell) {
    actions.push("accept", "cancel");
  } else if (status === "ACCEPTED" && canSell) {
    actions.push("convert");
  }

  const versions = Array.from({ length: quote.currentVersion ?? 1 }, (_, index) => index + 1);

  return (
    <section className="mt-6 space-y-5">
      <div className="rounded border p-3 text-sm">
        <p>
          {t(locale, "quote.stateLabel")}: <strong data-testid="quote-state">{quote.status}</strong> ·{" "}
          {t(locale, "quote.versionLabel")}: <span data-testid="quote-version">{shown.versionNumber}</span>{" "}
          <span data-testid="version-status">({shown.versionStatus})</span>
        </p>
        <p className="mt-1">
          {t(locale, "quote.total")}:{" "}
          <data value={shown.total} data-testid="quote-total">
            {formatMoney(shown.total, currency, locale)}
          </data>{" "}
          · {t(locale, "quote.validUntil")}: {formatValidUntil(shown.validUntil, locale)}
        </p>
        <p className="mt-1 text-xs text-slate-500">
          {t(locale, "quote.snapshotHash")}: <code>{shown.snapshotHash}</code>
        </p>
      </div>

      {problem ? <ProblemAlert problem={problem} locale={locale} /> : null}

      <div className="flex flex-wrap gap-2">
        {versions.map((versionNumber) => (
          <button
            key={versionNumber}
            type="button"
            disabled={busy}
            onClick={() => viewVersion(versionNumber)}
            aria-pressed={versionNumber === shown.versionNumber}
            className="rounded border px-2 py-1 text-xs"
          >
            {t(locale, "quote.versionHistory")} {versionNumber}
          </button>
        ))}
        {viewed ? (
          <button
            type="button"
            onClick={() => setViewed(null)}
            className="rounded border px-2 py-1 text-xs underline"
          >
            {t(locale, "quote.currentVersion")}
          </button>
        ) : null}
      </div>

      {shown.lines && shown.lines.length > 0 ? (
        <div>
          <h2 className="text-lg font-semibold">{t(locale, "quote.linesTitle")}</h2>
          <table className="mt-2 w-full text-left text-sm">
            <thead>
              <tr className="border-b">
                <th>{t(locale, "cart.columnSku")}</th>
                <th>{t(locale, "cart.columnQuantity")}</th>
                <th>{t(locale, "cart.columnTerm")}</th>
                <th>{t(locale, "cart.columnUnit")}</th>
                <th>{t(locale, "quote.discount")}</th>
                <th>{t(locale, "cart.columnTotal")}</th>
              </tr>
            </thead>
            <tbody>
              {shown.lines.map((line) => (
                <tr key={line.id} className="border-b">
                  <td className="font-mono text-xs">{line.skuId}</td>
                  <td>{line.quantity}</td>
                  <td>{line.termMonths ?? "—"}</td>
                  <td>{formatMoney(line.unitPrice, currency, locale)}</td>
                  <td>
                    {formatMoney(line.discountAmount, currency, locale)} ({formatPercentLabel(line.discountPercent)})
                  </td>
                  <td>{formatMoney(line.total, currency, locale)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      ) : null}

      <div>
        <h2 className="text-lg font-semibold">{t(locale, "quote.actionsTitle")}</h2>
        {actions.includes("convert") ? <p className="mt-2 text-xs text-slate-600">{t(locale, "order.convertHint")}</p> : null}
        {status === "PENDING_APPROVAL" && !canApprove ? (
          <p className="mt-2 text-sm text-slate-600">{t(locale, "quote.nowApprover")}</p>
        ) : null}
        {actions.length === 0 ? (
          <p className="mt-2 text-sm text-slate-600">
            {status === "PENDING_APPROVAL" && !canApprove
              ? t(locale, "quote.nowApprover")
              : t(locale, "quote.noActions")}
          </p>
        ) : (
          <form onSubmit={(event) => event.preventDefault()} className="mt-2 space-y-3">
            <div>
              <label className="text-sm" htmlFor="quote-reason">
                {t(locale, "quote.reasonLabel")}
              </label>
              <input
                id="quote-reason"
                className="ml-2 rounded border px-2 py-1 text-sm"
                value={reason}
                onChange={(event) => setReason(event.target.value)}
                placeholder={t(locale, "quote.reasonPlaceholder")}
              />
            </div>
            <div className="flex flex-wrap gap-2">
              {actions.map((action) => (
                <button
                  key={action}
                  type="button"
                  disabled={busy}
                  onClick={() => act(action)}
                  className={
                    action === "cancel" || action === "reject"
                      ? "rounded border px-3 py-1 text-sm"
                      : "rounded bg-slate-900 px-3 py-1 text-sm text-white"
                  }
                >
                  {busy ? t(locale, "quote.working") : t(locale, actionLabel(action))}
                </button>
              ))}
            </div>
          </form>
        )}
      </div>

      <div>
        <h2 className="text-lg font-semibold">{t(locale, "quote.transitionsTitle")}</h2>
        {transitions.length === 0 ? (
          <p className="mt-2 text-sm text-slate-600">{t(locale, "quote.noTransitions")}</p>
        ) : (
          <ol className="mt-2 list-decimal space-y-1 text-sm" data-testid="transitions">
            {transitions.map((transition, index) => (
              <li key={`${transition.occurredAt}-${index}`}>
                {transition.fromStatus ? `${transition.fromStatus} → ` : ""}
                {transition.toStatus} · {formatValidUntil(transition.occurredAt, locale)}
                {transition.reason ? ` · ${transition.reason}` : ""}
              </li>
            ))}
          </ol>
        )}
      </div>

      <Link className="text-sm underline" href="/quotes">
        {t(locale, "quote.back")}
      </Link>

      {conflict ? (
        <ConflictDialog
          problem={conflict}
          locale={locale}
          onReload={() => void reloadQuote()}
          onRetry={() => {
            setConflict(null);
            void convert();
          }}
          onClose={() => setConflict(null)}
        />
      ) : null}
    </section>
  );
}

function actionLabel(
  action: Action
): "quote.requestApproval" | "quote.approve" | "quote.reject" | "quote.send" | "quote.accept" | "quote.cancel" | "order.createFromQuote" {
  switch (action) {
    case "convert":
      return "order.createFromQuote";
    case "request-approval":
      return "quote.requestApproval";
    case "approve":
      return "quote.approve";
    case "reject":
      return "quote.reject";
    case "send":
      return "quote.send";
    case "accept":
      return "quote.accept";
    default:
      return "quote.cancel";
  }
}
