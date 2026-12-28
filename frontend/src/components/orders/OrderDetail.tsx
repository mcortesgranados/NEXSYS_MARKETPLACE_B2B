"use client";

import Link from "next/link";
import { useCallback, useEffect, useState } from "react";
import { ConflictDialog } from "@/components/orders/ConflictDialog";
import { ProblemAlert } from "@/components/ProblemAlert";
import { fetchApi } from "@/lib/api/client";
import type { OrderResponse } from "@/lib/api/types";
import { formatMoney, formatValidUntil, toAmountString } from "@/lib/catalog/format";
import { t, type Locale } from "@/lib/i18n";
import { isConflict } from "@/lib/orders/conflict";
import { isProblemError, type ProblemDetail } from "@/lib/problem";

const FALLBACK: ProblemDetail = { title: "Error", status: 500, code: "INTERNAL_ERROR" };

/** Roles que el backend habilita para confirmar y cancelar (matriz de PermissionCatalog: ADMIN, SALES_MANAGER, SALES). */
const ORDER_MANAGERS = ["ADMIN", "SALES_MANAGER", "SALES"];
const CONFIRMABLE = ["DRAFT", "PENDING_VALIDATION"];
const CANCELLABLE = ["DRAFT", "PENDING_VALIDATION", "CONFIRMED", "ALLOCATED", "ON_HOLD", "BACKORDER"];

type Action = "confirm" | "cancel";

type Props = { locale: Locale; orderId: string; roles: readonly string[] };

/**
 * Detalle de orden (FE-05): estado y credito, totales congelados, lineas, linea de tiempo de estados y
 * acciones de confirmar/cancelar. Un 409/412/422 abre `ConflictDialog` con la accion siguiente
 * (recargar o reintentar); el resto de errores se muestra con `ProblemAlert` por `code`.
 */
export function OrderDetail({ locale, orderId, roles }: Props) {
  const upper = roles.map((role) => role.trim().toUpperCase());
  const canManage = ORDER_MANAGERS.some((role) => upper.includes(role));

  const [order, setOrder] = useState<OrderResponse | null>(null);
  const [problem, setProblem] = useState<ProblemDetail | null>(null);
  const [conflict, setConflict] = useState<ProblemDetail | null>(null);
  const [busy, setBusy] = useState(false);
  const [loaded, setLoaded] = useState(false);
  const [reason, setReason] = useState("");
  const [pendingAction, setPendingAction] = useState<Action | null>(null);

  const load = useCallback(async () => {
    try {
      const current = await fetchApi<OrderResponse>(`/orders/${orderId}`);
      setOrder(current);
      setProblem(null);
    } catch (error: unknown) {
      setOrder(null);
      setProblem(isProblemError(error) ? error.problem : FALLBACK);
    } finally {
      setLoaded(true);
    }
  }, [orderId]);

  useEffect(() => {
    let active = true;
    fetchApi<OrderResponse>(`/orders/${orderId}`)
      .then((current) => {
        if (active) {
          setOrder(current);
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
  }, [orderId]);

  async function act(action: Action) {
    if (busy || !order) {
      return;
    }
    setBusy(true);
    setProblem(null);
    setPendingAction(action);
    const trimmed = reason.trim();
    const payload: Record<string, unknown> = {};
    if (trimmed) {
      payload.reason = trimmed;
    }
    const init: RequestInit = { method: "POST" };
    if (Object.keys(payload).length > 0) {
      init.headers = { "content-type": "application/json" };
      init.body = JSON.stringify(payload);
    }
    try {
      const next = await fetchApi<OrderResponse>(`/orders/${orderId}/${action}`, init);
      setOrder(next);
      setReason("");
      setPendingAction(null);
    } catch (error: unknown) {
      const detail = isProblemError(error) ? error.problem : FALLBACK;
      setProblem(detail);
      setPendingAction(action);
      if (isConflict(detail)) {
        setConflict(detail);
      }
    } finally {
      setBusy(false);
    }
  }

  async function reload() {
    setConflict(null);
    setBusy(true);
    await load();
    setBusy(false);
  }

  function retry() {
    const action = pendingAction;
    setConflict(null);
    if (action) {
      void act(action);
    }
  }

  if (!loaded) {
    return <p role="status">{t(locale, "order.loadingOne")}</p>;
  }
  if (!order) {
    return problem ? <ProblemAlert problem={problem} locale={locale} /> : null;
  }

  const status = order.status ?? "";
  const currency = order.currency ?? "COP";
  const actions: Action[] = [];
  if (canManage) {
    if (CONFIRMABLE.includes(status)) {
      actions.push("confirm");
    }
    if (CANCELLABLE.includes(status)) {
      actions.push("cancel");
    }
  }

  return (
    <section className="mt-6 space-y-5">
      <div className="rounded border p-3 text-sm">
        <p>
          {t(locale, "order.stateLabel")}: <strong data-testid="order-state">{order.status}</strong> ·{" "}
          {t(locale, "order.creditLabel")}: <span data-testid="order-credit">{order.creditStatus}</span>
        </p>
        <p className="mt-1">
          {t(locale, "order.total")}:{" "}
          <data value={toAmountString(order.total)} data-testid="order-total">
            {formatMoney(toAmountString(order.total), currency, locale)}
          </data>{" "}
          · {t(locale, "order.createdLabel")}: {formatValidUntil(order.createdAt, locale)}
        </p>
        <dl className="mt-1 grid grid-cols-[auto_1fr] gap-x-3 text-xs text-slate-600">
          <dt>{t(locale, "order.partnerLabel")}</dt>
          <dd className="font-mono">{order.partnerId}</dd>
          {order.quoteId ? (
            <>
              <dt>{t(locale, "order.quoteLabel")}</dt>
              <dd>
                <Link className="underline" href={`/quotes/${order.quoteId}`}>
                  {order.quoteId}
                </Link>
              </dd>
            </>
          ) : null}
        </dl>
      </div>

      {problem && !conflict ? <ProblemAlert problem={problem} locale={locale} /> : null}

      {order.lines && order.lines.length > 0 ? (
        <div>
          <h2 className="text-lg font-semibold">{t(locale, "order.linesTitle")}</h2>
          <table className="mt-2 w-full text-left text-sm">
            <thead>
              <tr className="border-b">
                <th>{t(locale, "cart.columnSku")}</th>
                <th>{t(locale, "cart.columnQuantity")}</th>
                <th>{t(locale, "cart.columnTerm")}</th>
                <th>{t(locale, "cart.columnUnit")}</th>
                <th>{t(locale, "order.discount")}</th>
                <th>{t(locale, "order.tax")}</th>
                <th>{t(locale, "cart.columnTotal")}</th>
                <th>{t(locale, "order.lineReservation")}</th>
              </tr>
            </thead>
            <tbody>
              {order.lines.map((line) => (
                <tr key={line.id} className="border-b">
                  <td className="font-mono text-xs">{line.skuId}</td>
                  <td>{line.quantity}</td>
                  <td>{line.termMonths ?? "—"}</td>
                  <td>{formatMoney(toAmountString(line.unitPrice), currency, locale)}</td>
                  <td>{formatMoney(toAmountString(line.discountAmount), currency, locale)}</td>
                  <td>{formatMoney(toAmountString(line.taxAmount), currency, locale)}</td>
                  <td>{formatMoney(toAmountString(line.total), currency, locale)}</td>
                  <td data-testid="line-status">{line.status}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      ) : null}

      <div>
        <h2 className="text-lg font-semibold">{t(locale, "order.actionsTitle")}</h2>
        {actions.length === 0 ? (
          <p className="mt-2 text-sm text-slate-600">{t(locale, "order.noActions")}</p>
        ) : (
          <form onSubmit={(event) => event.preventDefault()} className="mt-2 space-y-3">
            <p className="text-xs text-slate-600">{t(locale, "order.confirmHint")}</p>
            <div>
              <label className="text-sm" htmlFor="order-reason">
                {t(locale, "quote.reasonLabel")}
              </label>
              <input
                id="order-reason"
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
                  onClick={() => void act(action)}
                  className={
                    action === "cancel"
                      ? "rounded border px-3 py-1 text-sm"
                      : "rounded bg-slate-900 px-3 py-1 text-sm text-white"
                  }
                >
                  {busy ? t(locale, "order.working") : t(locale, action === "confirm" ? "order.confirm" : "order.cancel")}
                </button>
              ))}
            </div>
          </form>
        )}
      </div>

      <div>
        <h2 className="text-lg font-semibold">{t(locale, "order.historyTitle")}</h2>
        {!order.history || order.history.length === 0 ? (
          <p className="mt-2 text-sm text-slate-600">{t(locale, "order.historyEmpty")}</p>
        ) : (
          <ol className="mt-2 list-decimal space-y-1 text-sm" data-testid="order-history">
            {order.history.map((entry, index) => (
              <li key={`${entry.occurredAt}-${index}`} data-testid="order-history-entry">
                {entry.fromStatus ? `${entry.fromStatus} → ` : ""}
                {entry.toStatus} · {formatValidUntil(entry.occurredAt, locale)}
                {entry.reason ? ` · ${entry.reason}` : ""}
                {entry.actorId ? ` · ${entry.actorId.slice(0, 8)}` : ""}
              </li>
            ))}
          </ol>
        )}
      </div>

      <Link className="text-sm underline" href="/orders">
        {t(locale, "order.back")}
      </Link>

      {conflict ? (
        <ConflictDialog problem={conflict} locale={locale} onReload={reload} onRetry={retry} onClose={() => setConflict(null)} />
      ) : null}
    </section>
  );
}
