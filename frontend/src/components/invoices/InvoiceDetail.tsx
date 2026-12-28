"use client";

import Link from "next/link";
import { useCallback, useEffect, useRef, useState } from "react";
import { ConflictDialog, type ConflictLabels } from "@/components/orders/ConflictDialog";
import { ProblemAlert } from "@/components/ProblemAlert";
import { fetchApi } from "@/lib/api/client";
import type { InvoiceResponse } from "@/lib/api/types";
import { formatDay, formatMoney, formatValidUntil, toAmountString } from "@/lib/catalog/format";
import { t, type I18nKey, type Locale } from "@/lib/i18n";
import { isConflict } from "@/lib/orders/conflict";
import { isProblemError, type ProblemDetail } from "@/lib/problem";

const FALLBACK: ProblemDetail = { title: "Error", status: 500, code: "INTERNAL_ERROR" };

/** Roles con `invoice:issue` en la matriz del backend (ADMIN y FINANCE). */
const INVOICE_MANAGERS = ["ADMIN", "FINANCE"];

const CONFLICT_LABELS: ConflictLabels = {
  title: "invoice.conflictTitle",
  reload: "invoice.conflictReload",
  retry: "invoice.conflictRetry",
  nextReload: "invoice.nextReload",
  nextRetry: "invoice.nextRetry",
  nextNewKey: "invoice.nextNewKey"
};

type Action = "payment" | "credit-note";

type Props = { locale: Locale; invoiceId: string; roles: readonly string[] };

/** Tasa de impuesto tal como la envia el API (porcentaje, p. ej. 19.0000) → "19 %". */
function formatRate(rate: number | string | null | undefined, locale: Locale): string {
  const text = toAmountString(rate);
  if (!text) {
    return "";
  }
  const value = Number(text);
  if (!Number.isFinite(value)) {
    return `${text} %`;
  }
  const formatted = new Intl.NumberFormat(locale === "es" ? "es-CO" : "en-US", { maximumFractionDigits: 2 }).format(value);
  return `${formatted} %`;
}

/**
 * Detalle de factura (FE-06): cabecera, totales, lineas, notas credito y pagos. Registrar pago y
 * emitir nota credito solo se ofrece a ADMIN/FINANCE (permiso `invoice:issue`); el pago viaja con
 * `Idempotency-Key` estable entre reintentos. Un 409/412/422 abre `ConflictDialog`; el resto de
 * errores se muestra con `ProblemAlert` por `code`.
 */
export function InvoiceDetail({ locale, invoiceId, roles }: Props) {
  const upper = roles.map((role) => role.trim().toUpperCase());
  const canManage = INVOICE_MANAGERS.some((role) => upper.includes(role));

  const [invoice, setInvoice] = useState<InvoiceResponse | null>(null);
  const [problem, setProblem] = useState<ProblemDetail | null>(null);
  const [conflict, setConflict] = useState<ProblemDetail | null>(null);
  const [formError, setFormError] = useState<I18nKey | null>(null);
  const [busy, setBusy] = useState(false);
  const [loaded, setLoaded] = useState(false);
  const [pendingAction, setPendingAction] = useState<Action | null>(null);
  const [paymentReference, setPaymentReference] = useState("");
  const [paymentAmount, setPaymentAmount] = useState("");
  const [creditReason, setCreditReason] = useState("");
  const [creditAmount, setCreditAmount] = useState("");
  const paymentKey = useRef<string | null>(null);

  const load = useCallback(async () => {
    try {
      const current = await fetchApi<InvoiceResponse>(`/invoices/${invoiceId}`);
      setInvoice(current);
      setProblem(null);
    } catch (error: unknown) {
      setInvoice(null);
      setProblem(isProblemError(error) ? error.problem : FALLBACK);
    } finally {
      setLoaded(true);
    }
  }, [invoiceId]);

  useEffect(() => {
    let active = true;
    fetchApi<InvoiceResponse>(`/invoices/${invoiceId}`)
      .then((current) => {
        if (active) {
          setInvoice(current);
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
  }, [invoiceId]);

  async function submitPayment() {
    if (busy || !invoice) {
      return;
    }
    const reference = paymentReference.trim();
    const amount = Number(paymentAmount);
    if (!reference) {
      setFormError("invoice.validationReference");
      return;
    }
    if (!Number.isFinite(amount) || amount <= 0) {
      setFormError("invoice.validationAmount");
      return;
    }
    setFormError(null);
    setProblem(null);
    setBusy(true);
    setPendingAction("payment");
    if (!paymentKey.current) {
      paymentKey.current = crypto.randomUUID();
    }
    try {
      await fetchApi<InvoiceResponse>(`/invoices/${invoiceId}/payments`, {
        method: "POST",
        headers: { "content-type": "application/json", "Idempotency-Key": paymentKey.current },
        body: JSON.stringify({ paymentReference: reference, amount })
      });
      paymentKey.current = null;
      setPaymentReference("");
      setPaymentAmount("");
      setPendingAction(null);
      await load();
    } catch (error: unknown) {
      const detail = isProblemError(error) ? error.problem : FALLBACK;
      setProblem(detail);
      if (detail.code === "IDEMPOTENCY_KEY_REUSED" || detail.code === "IDEMPOTENCY_KEY_REQUIRED") {
        paymentKey.current = null;
      }
      if (isConflict(detail)) {
        setConflict(detail);
      }
    } finally {
      setBusy(false);
    }
  }

  async function submitCreditNote() {
    if (busy || !invoice) {
      return;
    }
    const reason = creditReason.trim();
    const amount = Number(creditAmount);
    if (!reason) {
      setFormError("invoice.validationReason");
      return;
    }
    if (!Number.isFinite(amount) || amount <= 0) {
      setFormError("invoice.validationAmount");
      return;
    }
    setFormError(null);
    setProblem(null);
    setBusy(true);
    setPendingAction("credit-note");
    try {
      await fetchApi<InvoiceResponse>(`/invoices/${invoiceId}/credit-notes`, {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({ reason, amount })
      });
      setCreditReason("");
      setCreditAmount("");
      setPendingAction(null);
      await load();
    } catch (error: unknown) {
      const detail = isProblemError(error) ? error.problem : FALLBACK;
      setProblem(detail);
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
    if (action === "payment") {
      void submitPayment();
    } else if (action === "credit-note") {
      void submitCreditNote();
    }
  }

  function retryNewKey() {
    setConflict(null);
    paymentKey.current = null;
    if (pendingAction === "payment") {
      void submitPayment();
    }
  }

  if (!loaded) {
    return <p role="status">{t(locale, "invoice.loadingOne")}</p>;
  }
  if (!invoice) {
    return problem ? <ProblemAlert problem={problem} locale={locale} /> : null;
  }

  const currency = invoice.currency ?? "COP";
  const money = (value: string | number | null | undefined) => formatMoney(toAmountString(value), currency, locale);

  return (
    <section className="mt-6 space-y-5">
      <div className="rounded border p-3 text-sm">
        <p>
          {t(locale, "invoice.stateLabel")}: <strong data-testid="invoice-state">{invoice.status}</strong> ·{" "}
          {t(locale, "invoice.currencyLabel")}: <span data-testid="invoice-currency">{currency}</span>
        </p>
        <p className="mt-1">
          {t(locale, "invoice.total")}:{" "}
          <data value={toAmountString(invoice.total)} data-testid="invoice-total">
            {money(invoice.total)}
          </data>{" "}
          · {t(locale, "invoice.outstanding")}:{" "}
          <strong data-testid="invoice-outstanding">{money(invoice.outstandingAmount)}</strong>
        </p>
        <dl className="mt-1 grid grid-cols-[auto_1fr] gap-x-3 text-xs text-slate-600">
          <dt>{t(locale, "invoice.partnerLabel")}</dt>
          <dd className="font-mono">{invoice.partnerId}</dd>
          <dt>{t(locale, "invoice.sourceLabel")}</dt>
          <dd>
            {invoice.sourceType}
            {invoice.orderId ? ` · ${invoice.orderId}` : ""}
          </dd>
          <dt>{t(locale, "invoice.issuedLabel")}</dt>
          <dd>{formatValidUntil(invoice.issuedAt, locale)}</dd>
          <dt>{t(locale, "invoice.dueLabel")}</dt>
          <dd>{formatDay(invoice.dueAt, locale)}</dd>
        </dl>
      </div>

      <dl className="grid grid-cols-2 gap-x-6 gap-y-1 rounded border p-3 text-sm sm:grid-cols-4" data-testid="invoice-totals">
        <div>
          <dt className="text-xs text-slate-600">{t(locale, "invoice.subtotal")}</dt>
          <dd data-testid="invoice-subtotal">{money(invoice.subtotal)}</dd>
        </div>
        <div>
          <dt className="text-xs text-slate-600">{t(locale, "invoice.tax")}</dt>
          <dd data-testid="invoice-tax">{money(invoice.taxTotal)}</dd>
        </div>
        <div>
          <dt className="text-xs text-slate-600">{t(locale, "invoice.rounding")}</dt>
          <dd data-testid="invoice-rounding">{money(invoice.roundingTotal)}</dd>
        </div>
        <div>
          <dt className="text-xs text-slate-600">{t(locale, "invoice.total")}</dt>
          <dd>{money(invoice.total)}</dd>
        </div>
        <div>
          <dt className="text-xs text-slate-600">{t(locale, "invoice.paid")}</dt>
          <dd data-testid="invoice-paid">{money(invoice.paidAmount)}</dd>
        </div>
        <div>
          <dt className="text-xs text-slate-600">{t(locale, "invoice.credited")}</dt>
          <dd data-testid="invoice-credited">{money(invoice.creditedAmount)}</dd>
        </div>
        <div>
          <dt className="text-xs text-slate-600">{t(locale, "invoice.outstanding")}</dt>
          <dd>{money(invoice.outstandingAmount)}</dd>
        </div>
      </dl>

      {problem && !conflict ? <ProblemAlert problem={problem} locale={locale} /> : null}

      {invoice.lines && invoice.lines.length > 0 ? (
        <div>
          <h2 className="text-lg font-semibold">{t(locale, "invoice.linesTitle")}</h2>
          <table className="mt-2 w-full text-left text-sm" data-testid="invoice-lines">
            <thead>
              <tr className="border-b">
                <th>{t(locale, "invoice.columnDescription")}</th>
                <th>{t(locale, "cart.columnQuantity")}</th>
                <th>{t(locale, "cart.columnUnit")}</th>
                <th>{t(locale, "invoice.columnTaxRate")}</th>
                <th>{t(locale, "invoice.columnTax")}</th>
                <th>{t(locale, "cart.columnTotal")}</th>
              </tr>
            </thead>
            <tbody>
              {invoice.lines.map((line) => (
                <tr key={line.id} className="border-b">
                  <td>{line.description}</td>
                  <td>{line.quantity}</td>
                  <td>{money(line.unitPrice)}</td>
                  <td>{formatRate(line.taxRate, locale)}</td>
                  <td>{money(line.taxAmount)}</td>
                  <td data-testid="invoice-line-total">{money(line.total)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      ) : null}

      <div>
        <h2 className="text-lg font-semibold">{t(locale, "invoice.creditNotesTitle")}</h2>
        {!invoice.creditNotes || invoice.creditNotes.length === 0 ? (
          <p className="mt-2 text-sm text-slate-600">{t(locale, "invoice.creditNotesEmpty")}</p>
        ) : (
          <table className="mt-2 w-full text-left text-sm" data-testid="invoice-credit-notes">
            <thead>
              <tr className="border-b">
                <th>{t(locale, "invoice.columnReason")}</th>
                <th>{t(locale, "invoice.columnDate")}</th>
                <th>{t(locale, "invoice.columnStatus")}</th>
                <th>{t(locale, "invoice.paymentAmount")}</th>
              </tr>
            </thead>
            <tbody>
              {invoice.creditNotes.map((creditNote) => (
                <tr key={creditNote.id} className="border-b">
                  <td>{creditNote.reason}</td>
                  <td>{formatValidUntil(creditNote.issuedAt, locale)}</td>
                  <td>{creditNote.status}</td>
                  <td>{formatMoney(toAmountString(creditNote.amount), creditNote.currency ?? currency, locale)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>

      <div>
        <h2 className="text-lg font-semibold">{t(locale, "invoice.paymentsTitle")}</h2>
        {!invoice.payments || invoice.payments.length === 0 ? (
          <p className="mt-2 text-sm text-slate-600">{t(locale, "invoice.paymentsEmpty")}</p>
        ) : (
          <table className="mt-2 w-full text-left text-sm" data-testid="invoice-payments">
            <thead>
              <tr className="border-b">
                <th>{t(locale, "invoice.columnReference")}</th>
                <th>{t(locale, "invoice.columnDate")}</th>
                <th>{t(locale, "invoice.paymentAmount")}</th>
              </tr>
            </thead>
            <tbody>
              {invoice.payments.map((payment) => (
                <tr key={payment.id} className="border-b">
                  <td className="font-mono text-xs">{payment.paymentReference}</td>
                  <td>{formatValidUntil(payment.allocatedAt, locale)}</td>
                  <td data-testid="invoice-payment-amount">{money(payment.amount)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>

      <div>
        <h2 className="text-lg font-semibold">{t(locale, "invoice.actionsTitle")}</h2>
        {!canManage ? (
          <p className="mt-2 text-sm text-slate-600">{t(locale, "invoice.noActions")}</p>
        ) : (
          <>
            <p className="mt-1 text-xs text-slate-600">{t(locale, "invoice.actionsHint")}</p>
            {formError ? (
              <p role="alert" className="mt-2 text-sm text-red-700">
                {t(locale, formError)}
              </p>
            ) : null}
            <div className="mt-3 grid gap-4 md:grid-cols-2">
              <form
                aria-label={t(locale, "invoice.paymentTitle")}
                onSubmit={(event) => {
                  event.preventDefault();
                  void submitPayment();
                }}
                className="space-y-2 rounded border p-3"
              >
                <h3 className="text-sm font-semibold">{t(locale, "invoice.paymentTitle")}</h3>
                <div>
                  <label className="block text-xs" htmlFor="payment-reference">
                    {t(locale, "invoice.paymentReference")}
                  </label>
                  <input
                    id="payment-reference"
                    className="mt-1 w-full rounded border px-2 py-1 text-sm"
                    value={paymentReference}
                    onChange={(event) => {
                      setFormError(null);
                      setPaymentReference(event.target.value);
                    }}
                  />
                </div>
                <div>
                  <label className="block text-xs" htmlFor="payment-amount">
                    {t(locale, "invoice.paymentAmount")}
                  </label>
                  <input
                    id="payment-amount"
                    type="number"
                    min="0"
                    step="0.01"
                    className="mt-1 w-full rounded border px-2 py-1 text-sm"
                    value={paymentAmount}
                    onChange={(event) => {
                      setFormError(null);
                      setPaymentAmount(event.target.value);
                    }}
                  />
                </div>
                <button type="submit" disabled={busy} className="rounded bg-slate-900 px-3 py-1 text-sm text-white">
                  {busy && pendingAction === "payment"
                    ? t(locale, "invoice.paymentWorking")
                    : t(locale, "invoice.paymentSubmit")}
                </button>
              </form>

              <form
                aria-label={t(locale, "invoice.creditNoteTitle")}
                onSubmit={(event) => {
                  event.preventDefault();
                  void submitCreditNote();
                }}
                className="space-y-2 rounded border p-3"
              >
                <h3 className="text-sm font-semibold">{t(locale, "invoice.creditNoteTitle")}</h3>
                <div>
                  <label className="block text-xs" htmlFor="credit-reason">
                    {t(locale, "invoice.creditNoteReason")}
                  </label>
                  <input
                    id="credit-reason"
                    className="mt-1 w-full rounded border px-2 py-1 text-sm"
                    value={creditReason}
                    onChange={(event) => {
                      setFormError(null);
                      setCreditReason(event.target.value);
                    }}
                  />
                </div>
                <div>
                  <label className="block text-xs" htmlFor="credit-amount">
                    {t(locale, "invoice.creditNoteAmount")}
                  </label>
                  <input
                    id="credit-amount"
                    type="number"
                    min="0"
                    step="0.01"
                    className="mt-1 w-full rounded border px-2 py-1 text-sm"
                    value={creditAmount}
                    onChange={(event) => {
                      setFormError(null);
                      setCreditAmount(event.target.value);
                    }}
                  />
                </div>
                <button type="submit" disabled={busy} className="rounded border px-3 py-1 text-sm">
                  {busy && pendingAction === "credit-note"
                    ? t(locale, "invoice.creditNoteWorking")
                    : t(locale, "invoice.creditNoteSubmit")}
                </button>
              </form>
            </div>
          </>
        )}
      </div>

      <Link className="text-sm underline" href="/invoices">
        {t(locale, "invoice.back")}
      </Link>

      {conflict ? (
        <ConflictDialog
          problem={conflict}
          locale={locale}
          labels={CONFLICT_LABELS}
          onReload={reload}
          onRetry={retry}
          onRetryNewKey={retryNewKey}
          onClose={() => setConflict(null)}
        />
      ) : null}
    </section>
  );
}
