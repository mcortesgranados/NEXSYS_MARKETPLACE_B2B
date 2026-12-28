"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { ProblemAlert } from "@/components/ProblemAlert";
import { fetchApi } from "@/lib/api/client";
import type { InvoiceSummaryResponse } from "@/lib/api/types";
import { formatDay, formatMoney, toAmountString } from "@/lib/catalog/format";
import { t, type Locale } from "@/lib/i18n";
import { isProblemError, type ProblemDetail } from "@/lib/problem";

const FALLBACK: ProblemDetail = { title: "Error", status: 500, code: "INTERNAL_ERROR" };

/** Estados de InvoiceStatus en el backend; el API valida el resto con 400 VALIDATION_FAILED. */
const STATUSES = ["DRAFT", "ISSUED", "PARTIALLY_PAID", "PAID", "OVERDUE", "VOID", "CREDITED"] as const;

/**
 * Listado de facturas del portal (FE-06): `GET /invoices?status=` devuelve la lista completa del
 * tenant (sin paginar), con filtro por estado, vacio con siguiente paso y `ProblemAlert` por `code`.
 */
export function InvoiceList({ locale }: { locale: Locale }) {
  const [status, setStatus] = useState("");
  const [items, setItems] = useState<InvoiceSummaryResponse[] | null>(null);
  const [problem, setProblem] = useState<ProblemDetail | null>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    let active = true;
    const query = `/invoices${status ? `?status=${encodeURIComponent(status)}` : ""}`;
    fetchApi<InvoiceSummaryResponse[]>(query)
      .then((response) => {
        if (active) {
          setItems(response);
          setProblem(null);
        }
      })
      .catch((error: unknown) => {
        if (active) {
          setItems(null);
          setProblem(isProblemError(error) ? error.problem : FALLBACK);
        }
      })
      .finally(() => {
        if (active) {
          setLoading(false);
        }
      });
    return () => {
      active = false;
    };
  }, [status]);

  if (loading) {
    return <p role="status">{t(locale, "invoice.loading")}</p>;
  }
  if (problem) {
    return <ProblemAlert problem={problem} locale={locale} />;
  }

  const list = items ?? [];

  return (
    <section className="mt-6 space-y-4">
      <div className="flex flex-wrap items-center gap-3">
        <label className="text-sm" htmlFor="invoice-status-filter">
          {t(locale, "invoice.filterLabel")}
        </label>
        <select
          id="invoice-status-filter"
          className="rounded border px-2 py-1 text-sm"
          value={status}
          onChange={(event) => {
            setLoading(true);
            setStatus(event.target.value);
          }}
        >
          <option value="">{t(locale, "invoice.filterAll")}</option>
          {STATUSES.map((item) => (
            <option key={item} value={item}>
              {item}
            </option>
          ))}
        </select>
      </div>

      {list.length === 0 ? (
        <div>
          <p>{t(locale, "invoice.empty")}</p>
          <p className="mt-1 text-sm text-slate-600">{t(locale, "invoice.emptyHint")}</p>
        </div>
      ) : (
        <table className="w-full text-left text-sm" data-testid="invoice-table">
          <thead>
            <tr className="border-b">
              <th>{t(locale, "invoice.columnNumber")}</th>
              <th>{t(locale, "invoice.columnStatus")}</th>
              <th>{t(locale, "invoice.columnTotal")}</th>
              <th>{t(locale, "invoice.columnOutstanding")}</th>
              <th>{t(locale, "invoice.columnDue")}</th>
              <th />
            </tr>
          </thead>
          <tbody>
            {list.map((invoice) => {
              const currency = invoice.currency ?? "COP";
              return (
                <tr key={invoice.id} className="border-b">
                  <td className="font-mono text-xs" data-testid="invoice-number">
                    {invoice.invoiceNumber ?? (invoice.id ?? "").slice(0, 8)}
                  </td>
                  <td data-testid="invoice-status">{invoice.status}</td>
                  <td>
                    <data value={toAmountString(invoice.total)}>
                      {formatMoney(toAmountString(invoice.total), currency, locale)}
                    </data>
                  </td>
                  <td data-testid="invoice-outstanding">
                    {formatMoney(toAmountString(invoice.outstandingAmount), currency, locale)}
                  </td>
                  <td>{formatDay(invoice.dueAt, locale)}</td>
                  <td>
                    <Link className="underline" href={`/invoices/${invoice.id}`}>
                      {t(locale, "invoice.open")}
                    </Link>
                  </td>
                </tr>
              );
            })}
          </tbody>
        </table>
      )}
    </section>
  );
}
