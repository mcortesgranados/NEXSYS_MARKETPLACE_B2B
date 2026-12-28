"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { ProblemAlert } from "@/components/ProblemAlert";
import { fetchApi } from "@/lib/api/client";
import type { OrderPageResponse } from "@/lib/api/types";
import { formatMoney, formatValidUntil, toAmountString } from "@/lib/catalog/format";
import { t, type Locale } from "@/lib/i18n";
import { isProblemError, type ProblemDetail } from "@/lib/problem";

const FALLBACK: ProblemDetail = { title: "Error", status: 500, code: "INTERNAL_ERROR" };
const PAGE_SIZE = 20;

/** Estados que el filtro ofrece; el API valida el resto con 400 VALIDATION_FAILED. */
const STATUSES = [
  "DRAFT",
  "PENDING_VALIDATION",
  "CONFIRMED",
  "ALLOCATED",
  "PARTIALLY_FULFILLED",
  "FULFILLED",
  "INVOICED",
  "CLOSED",
  "ON_HOLD",
  "BACKORDER",
  "CANCELLED",
  "RETURNED"
] as const;

/** Listado de ordenes del portal (FE-05): estado, total congelado, fecha y partner, con filtro y paginacion. */
export function OrderList({ locale }: { locale: Locale }) {
  const [page, setPage] = useState(0);
  const [status, setStatus] = useState("");
  const [data, setData] = useState<OrderPageResponse | null>(null);
  const [problem, setProblem] = useState<ProblemDetail | null>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    let active = true;
    const query = `/orders?page=${page}&size=${PAGE_SIZE}${status ? `&status=${encodeURIComponent(status)}` : ""}`;
    fetchApi<OrderPageResponse>(query)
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
  }, [page, status]);

  if (loading) {
    return <p role="status">{t(locale, "order.loading")}</p>;
  }
  if (problem) {
    return <ProblemAlert problem={problem} locale={locale} />;
  }

  const items = data?.items ?? [];
  const totalPages = data?.totalPages ?? 0;

  return (
    <section className="mt-6 space-y-4">
      <div className="flex flex-wrap items-center gap-3">
        <label className="text-sm" htmlFor="order-status-filter">
          {t(locale, "order.filterLabel")}
        </label>
        <select
          id="order-status-filter"
          className="rounded border px-2 py-1 text-sm"
          value={status}
          onChange={(event) => {
            setLoading(true);
            setPage(0);
            setStatus(event.target.value);
          }}
        >
          <option value="">{t(locale, "order.filterAll")}</option>
          {STATUSES.map((item) => (
            <option key={item} value={item}>
              {item}
            </option>
          ))}
        </select>
      </div>

      {items.length === 0 ? (
        <div>
          <p>{t(locale, "order.empty")}</p>
          <p className="mt-1 text-sm text-slate-600">{t(locale, "order.emptyHint")}</p>
        </div>
      ) : (
        <>
          <table className="w-full text-left text-sm">
            <thead>
              <tr className="border-b">
                <th>{t(locale, "order.columnId")}</th>
                <th>{t(locale, "order.columnStatus")}</th>
                <th>{t(locale, "order.columnTotal")}</th>
                <th>{t(locale, "order.columnCreated")}</th>
                <th>{t(locale, "order.columnPartner")}</th>
                <th />
              </tr>
            </thead>
            <tbody>
              {items.map((order) => (
                <tr key={order.id} className="border-b">
                  <td className="font-mono text-xs" data-testid="order-id">
                    {(order.id ?? "").slice(0, 8)}
                  </td>
                  <td data-testid="order-status">{order.status}</td>
                  <td>
                    <data value={toAmountString(order.total)}>
                      {formatMoney(toAmountString(order.total), order.currency ?? "COP", locale)}
                    </data>
                  </td>
                  <td>{formatValidUntil(order.createdAt, locale)}</td>
                  <td className="font-mono text-xs">{order.partnerId}</td>
                  <td>
                    <Link className="underline" href={`/orders/${order.id}`}>
                      {t(locale, "order.open")}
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
            <span>{t(locale, "catalog.pageInfo", { page: page + 1, totalPages: Math.max(totalPages, 1) })}</span>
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
        </>
      )}
    </section>
  );
}
