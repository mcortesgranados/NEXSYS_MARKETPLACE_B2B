"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { ProblemAlert } from "@/components/ProblemAlert";
import { fetchApi } from "@/lib/api/client";
import type { QuotePageResponse } from "@/lib/api/types";
import { formatMoney, formatValidUntil } from "@/lib/catalog/format";
import { t, type Locale } from "@/lib/i18n";
import { isProblemError, type ProblemDetail } from "@/lib/problem";

const FALLBACK: ProblemDetail = { title: "Error", status: 500, code: "INTERNAL_ERROR" };
const PAGE_SIZE = 20;

/** Listado de cotizaciones del portal (FE-04): version vigente, total y paginacion. */
export function QuoteList({ locale }: { locale: Locale }) {
  const [page, setPage] = useState(0);
  const [data, setData] = useState<QuotePageResponse | null>(null);
  const [problem, setProblem] = useState<ProblemDetail | null>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    let active = true;
    fetchApi<QuotePageResponse>(`/quotes?page=${page}&size=${PAGE_SIZE}`)
      .then((response) => {
        if (active) {
          setData(response);
          setProblem(null);
        }
      })
      .catch((error: unknown) => {
        if (active) {
          setData(null);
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
  }, [page]);

  if (loading) {
    return <p role="status">{t(locale, "quote.loading")}</p>;
  }
  if (problem) {
    return <ProblemAlert problem={problem} locale={locale} />;
  }

  const items = data?.items ?? [];
  const totalPages = data?.totalPages ?? 0;

  if (items.length === 0) {
    return (
      <section className="mt-6">
        <p>{t(locale, "quote.empty")}</p>
        <p className="mt-1 text-sm text-slate-600">{t(locale, "quote.emptyHint")}</p>
      </section>
    );
  }

  return (
    <section className="mt-6 space-y-4">
      <table className="w-full text-left text-sm">
        <thead>
          <tr className="border-b">
            <th>{t(locale, "quote.columnNumber")}</th>
            <th>{t(locale, "quote.columnStatus")}</th>
            <th>{t(locale, "quote.columnVersion")}</th>
            <th>{t(locale, "quote.columnTotal")}</th>
            <th>{t(locale, "quote.columnValidUntil")}</th>
            <th>{t(locale, "quote.columnPartner")}</th>
            <th />
          </tr>
        </thead>
        <tbody>
          {items.map((quote) => (
            <tr key={quote.id} className="border-b">
              <td data-testid="quote-number">{quote.number}</td>
              <td data-testid="quote-status">{quote.status}</td>
              <td>{quote.currentVersion}</td>
              <td>
                <data value={quote.total}>{formatMoney(quote.total, quote.currency ?? "COP", locale)}</data>
              </td>
              <td>{formatValidUntil(quote.validUntil, locale)}</td>
              <td className="font-mono text-xs">{quote.partnerId}</td>
              <td>
                <Link className="underline" href={`/quotes/${quote.id}`}>
                  {t(locale, "quote.open")}
                </Link>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      <div className="flex items-center gap-3">
        <button
          type="button"
          disabled={page === 0}
          onClick={() => {
            setLoading(true);
            setPage((current) => Math.max(current - 1, 0));
          }}
          className="rounded border px-3 py-1 text-sm"
        >
          {t(locale, "catalog.previous")}
        </button>
        <span>
          {t(locale, "catalog.pageInfo", { page: page + 1, totalPages: Math.max(totalPages, 1) })}
        </span>
        <button
          type="button"
          disabled={page + 1 >= totalPages}
          onClick={() => {
            setLoading(true);
            setPage((current) => current + 1);
          }}
          className="rounded border px-3 py-1 text-sm"
        >
          {t(locale, "catalog.next")}
        </button>
      </div>
    </section>
  );
}
