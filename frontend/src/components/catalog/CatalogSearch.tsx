"use client";

import Link from "next/link";
import { useCallback, useEffect, useState, type FormEvent } from "react";
import { ProblemAlert } from "@/components/ProblemAlert";
import { fetchApi } from "@/lib/api/client";
import type { CatalogSearchItemResponse, CatalogSearchResponse } from "@/lib/api/types";
import { attrPair, buildSearchQuery, skuHref, toggleAttr } from "@/lib/catalog/search";
import { t, type Locale } from "@/lib/i18n";
import { isProblemError, type ProblemDetail } from "@/lib/problem";

type Props = {
  locale: Locale;
  partnerId: string;
};

const FALLBACK_PROBLEM: ProblemDetail = { title: "Error", status: 500, code: "INTERNAL_ERROR" };

/**
 * Busqueda del catalogo (FE-02, WF-11): texto libre, filtros por los facetas que devuelve el API,
 * paginacion y enlace a la ficha de SKU. Toda la elegibilidad (autorizacion + contrato) la decide el
 * backend: si no hay SKU autorizados, el API responde vacio y aqui se muestra un estado vacio que
 * ensena el siguiente paso (11 §5.6). El partner viaja en la URL porque `/me` aun no lo expone.
 */
export function CatalogSearch({ locale, partnerId: initialPartnerId }: Props) {
  const [partnerId, setPartnerId] = useState(initialPartnerId);
  const [partnerDraft, setPartnerDraft] = useState(initialPartnerId);
  const [queryDraft, setQueryDraft] = useState("");
  const [q, setQ] = useState("");
  const [attrs, setAttrs] = useState<string[]>([]);
  const [page, setPage] = useState(0);
  const [data, setData] = useState<CatalogSearchResponse | null>(null);
  const [problem, setProblem] = useState<ProblemDetail | null>(null);
  const [loading, setLoading] = useState(Boolean(initialPartnerId));

  useEffect(() => {
    if (!partnerId) {
      return;
    }
    let active = true;
    fetchApi<CatalogSearchResponse>(`/catalog/search?${buildSearchQuery({ partnerId, q, attrs, page })}`)
      .then((response) => {
        if (active) {
          setData(response);
          setProblem(null);
        }
      })
      .catch((error: unknown) => {
        if (active) {
          setData(null);
          setProblem(isProblemError(error) ? error.problem : FALLBACK_PROBLEM);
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
  }, [partnerId, q, attrs, page]);

  const applyPartner = useCallback(
    (event: FormEvent<HTMLFormElement>) => {
      event.preventDefault();
      const next = partnerDraft.trim();
      setPartnerId(next);
      setPage(0);
      setData(null);
      setProblem(null);
      if (next) {
        setLoading(true);
      }
    },
    [partnerDraft]
  );

  const applySearch = useCallback(
    (event: FormEvent<HTMLFormElement>) => {
      event.preventDefault();
      setQ(queryDraft.trim());
      setPage(0);
      setLoading(true);
    },
    [queryDraft]
  );

  const items: CatalogSearchItemResponse[] = data?.items ?? [];
  const facets: Array<[string, Record<string, number>]> = Object.entries(
    (data?.facets ?? {}) as Record<string, Record<string, number>>
  );
  const totalPages = data?.totalPages ?? 0;

  return (
    <section aria-label={t(locale, "catalog.title")} className="mt-6 space-y-6">
      {!partnerId ? (
        <form onSubmit={applyPartner} className="space-y-3 rounded-lg border border-slate-200 bg-white p-5">
          <p className="text-sm text-slate-700">{t(locale, "catalog.partnerRequired")}</p>
          <div className="flex flex-col gap-1">
            <label htmlFor="partner" className="text-sm font-medium text-slate-800">
              {t(locale, "catalog.partnerLabel")}
            </label>
            <input
              id="partner"
              name="partner"
              value={partnerDraft}
              onChange={(event) => setPartnerDraft(event.target.value)}
              placeholder={t(locale, "catalog.partnerPlaceholder")}
              className="w-full rounded-md border border-slate-300 px-3 py-2 text-sm"
            />
          </div>
          <button type="submit" className="rounded-md bg-blue-700 px-3 py-2 text-sm font-medium text-white">
            {t(locale, "catalog.partnerApply")}
          </button>
        </form>
      ) : (
        <>
          <form onSubmit={applySearch} className="flex flex-wrap items-end gap-3" role="search">
            <div className="flex flex-1 flex-col gap-1">
              <label htmlFor="q" className="text-sm font-medium text-slate-800">
                {t(locale, "catalog.searchLabel")}
              </label>
              <input
                id="q"
                name="q"
                value={queryDraft}
                onChange={(event) => setQueryDraft(event.target.value)}
                placeholder={t(locale, "catalog.searchPlaceholder")}
                className="w-full rounded-md border border-slate-300 px-3 py-2 text-sm"
              />
            </div>
            <button type="submit" className="rounded-md bg-blue-700 px-3 py-2 text-sm font-medium text-white">
              {t(locale, "catalog.searchAction")}
            </button>
          </form>

          {problem ? <ProblemAlert problem={problem} locale={locale} /> : null}
          {loading ? (
            <p role="status" className="text-sm text-slate-600">
              {t(locale, "catalog.loading")}
            </p>
          ) : null}

          {data ? (
            <p data-testid="eligible-count" className="text-sm text-slate-700">
              {t(locale, "catalog.eligibleCount", { count: data.eligibleCount ?? 0 })}
            </p>
          ) : null}

          <div>
            <h2 className="text-sm font-semibold uppercase tracking-wide text-slate-600">
              {t(locale, "catalog.filtersTitle")}
            </h2>
            {facets.length === 0 ? (
              <p className="mt-2 text-sm text-slate-600">{t(locale, "catalog.facetsEmpty")}</p>
            ) : (
              <ul className="mt-2 flex flex-wrap gap-2">
                {facets.flatMap(([code, values]) =>
                  Object.entries(values).map(([value, count]) => {
                    const pair = attrPair(code, value);
                    const pressed = attrs.includes(pair);
                    return (
                      <li key={pair}>
                        <button
                          type="button"
                          aria-pressed={pressed}
                          onClick={() => {
                            setAttrs((current) => toggleAttr(current, pair));
                            setPage(0);
                            setLoading(true);
                          }}
                          className={`rounded-full border px-3 py-1 text-xs ${
                            pressed
                              ? "border-blue-700 bg-blue-700 text-white"
                              : "border-slate-300 bg-white text-slate-700"
                          }`}
                        >
                          {`${code}: ${value} (${count})`}
                        </button>
                      </li>
                    );
                  })
                )}
              </ul>
            )}
          </div>

          <div>
            <h2 className="text-sm font-semibold uppercase tracking-wide text-slate-600">
              {t(locale, "catalog.resultsTitle")}
            </h2>
            {data && items.length === 0 && !loading ? (
              <div className="mt-2 rounded-lg border border-slate-200 bg-white p-5 text-sm text-slate-700">
                <p className="font-medium">{t(locale, "catalog.empty")}</p>
                <p className="mt-1">{t(locale, "catalog.emptyHint")}</p>
              </div>
            ) : (
              <ul className="mt-2 space-y-3" data-testid="catalog-results">
                {items.map((item) => (
                  <li key={item.skuId} className="rounded-lg border border-slate-200 bg-white p-4">
                    <Link
                      href={skuHref(partnerId, item.skuId ?? "")}
                      className="text-base font-semibold text-blue-700 hover:underline"
                    >
                      {item.productName}
                    </Link>
                    <p className="text-sm text-slate-700">
                      {`${item.skuCode} · ${item.name}`}
                    </p>
                    <p className="text-xs text-slate-600">
                      {[item.categoryName, item.licenseType].filter(Boolean).join(" · ")}
                    </p>
                    {item.attributes && Object.keys(item.attributes).length > 0 ? (
                      <p className="mt-1 text-xs text-slate-600">
                        {`${t(locale, "catalog.attributes")}: `}
                        {Object.entries(item.attributes)
                          .map(([code, value]) => `${code}=${value}`)
                          .join(", ")}
                      </p>
                    ) : null}
                  </li>
                ))}
              </ul>
            )}
          </div>

          {data && totalPages > 1 ? (
            <nav aria-label={t(locale, "catalog.resultsTitle")} className="flex items-center gap-3 text-sm">
              <button
                type="button"
                disabled={page <= 0}
                onClick={() => {
                  setPage((current) => Math.max(0, current - 1));
                  setLoading(true);
                }}
                className="rounded-md border border-slate-300 px-3 py-1 disabled:opacity-40"
              >
                {t(locale, "catalog.previous")}
              </button>
              <span data-testid="page-info">
                {t(locale, "catalog.pageInfo", { page: page + 1, totalPages })}
              </span>
              <button
                type="button"
                disabled={page + 1 >= totalPages}
                onClick={() => {
                  setPage((current) => current + 1);
                  setLoading(true);
                }}
                className="rounded-md border border-slate-300 px-3 py-1 disabled:opacity-40"
              >
                {t(locale, "catalog.next")}
              </button>
            </nav>
          ) : null}
        </>
      )}
    </section>
  );
}
