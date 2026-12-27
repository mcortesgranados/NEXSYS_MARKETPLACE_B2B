"use client";

import Link from "next/link";
import { useCallback, useEffect, useState, type FormEvent } from "react";
import { ProblemAlert } from "@/components/ProblemAlert";
import { fetchApi } from "@/lib/api/client";
import type {
  CatalogSearchItemResponse,
  CatalogSearchResponse,
  PriceCalculationRequest,
  PriceCalculationResponse,
  PricingStep
} from "@/lib/api/types";
import { formatMoney, formatPercentLabel, formatValidUntil } from "@/lib/catalog/format";
import { buildSkuQuery } from "@/lib/catalog/search";
import { t, type Locale } from "@/lib/i18n";
import { isProblemError, type ProblemDetail } from "@/lib/problem";

type Props = {
  locale: Locale;
  skuId: string;
  partnerId: string;
};

const FALLBACK_PROBLEM: ProblemDetail = { title: "Error", status: 500, code: "INTERNAL_ERROR" };

/**
 * Ficha de SKU (FE-02): carga el SKU elegible con `GET /catalog/search?skuId=` (un SKU no autorizado o
 * no publicado responde vacio: se muestra como no disponible) y pide el precio a
 * `POST /pricing/calculations`. El portal solo formatea: el precio final, el descuento, la vigencia y
 * el desglose de 7 pasos se muestran tal como los devuelve el API (11 §5.1 y §5.2).
 */
export function SkuDetail({ locale, skuId, partnerId }: Props) {
  const [item, setItem] = useState<CatalogSearchItemResponse | null>(null);
  const [loaded, setLoaded] = useState(false);
  const [problem, setProblem] = useState<ProblemDetail | null>(null);
  const [quantity, setQuantity] = useState("1");
  const [termMonths, setTermMonths] = useState("");
  const [calculation, setCalculation] = useState<PriceCalculationResponse | null>(null);
  const [priceProblem, setPriceProblem] = useState<ProblemDetail | null>(null);
  const [calculating, setCalculating] = useState(false);

  useEffect(() => {
    if (!partnerId || !skuId) {
      return;
    }
    let active = true;
    fetchApi<CatalogSearchResponse>(`/catalog/search?${buildSkuQuery(partnerId, skuId)}`)
      .then((response) => {
        if (active) {
          setItem(response.items?.[0] ?? null);
          setProblem(null);
          setLoaded(true);
        }
      })
      .catch((error: unknown) => {
        if (active) {
          setProblem(isProblemError(error) ? error.problem : FALLBACK_PROBLEM);
          setLoaded(true);
        }
      });
    return () => {
      active = false;
    };
  }, [partnerId, skuId]);

  const calculate = useCallback(
    (event: FormEvent<HTMLFormElement>) => {
      event.preventDefault();
      const units = Number(quantity);
      if (!Number.isFinite(units) || units < 1) {
        return;
      }
      const body: PriceCalculationRequest = { partnerId, skuId, quantity: units };
      if (termMonths.trim().length > 0) {
        body.termMonths = Number(termMonths);
      }
      setCalculating(true);
      setPriceProblem(null);
      fetchApi<PriceCalculationResponse>("/pricing/calculations", {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify(body)
      })
        .then((response) => setCalculation(response))
        .catch((error: unknown) => {
          setCalculation(null);
          setPriceProblem(isProblemError(error) ? error.problem : FALLBACK_PROBLEM);
        })
        .finally(() => setCalculating(false));
    },
    [partnerId, skuId, quantity, termMonths]
  );

  const missing = !partnerId || !skuId;

  if (problem) {
    return (
      <div className="mt-6">
        <ProblemAlert problem={problem} locale={locale} />
      </div>
    );
  }

  if (!loaded && !missing) {
    return (
      <p role="status" className="mt-6 text-sm text-slate-600">
        {t(locale, "sku.loading")}
      </p>
    );
  }

  if (!item) {
    return (
      <div className="mt-6 space-y-3 rounded-lg border border-slate-200 bg-white p-5">
        <p className="font-medium text-slate-800">{t(locale, "sku.unavailable")}</p>
        <p className="text-sm text-slate-600">{t(locale, "sku.unavailableHint")}</p>
        <Link href="/catalog" className="text-sm text-blue-700 hover:underline">
          {t(locale, "sku.back")}
        </Link>
      </div>
    );
  }

  const currency = calculation?.currency ?? "";
  const breakdown: PricingStep[] = Array.isArray(calculation?.breakdown) ? (calculation.breakdown as PricingStep[]) : [];

  return (
    <div className="mt-6 space-y-6">
      <section className="rounded-lg border border-slate-200 bg-white p-5">
        <h2 className="text-xl font-semibold text-slate-900">{item.productName}</h2>
        <p className="text-sm text-slate-700">{`${item.skuCode} · ${item.name}`}</p>
        <dl className="mt-3 grid grid-cols-[auto_1fr] gap-x-4 gap-y-1 text-sm">
          <dt className="font-medium text-slate-600">{t(locale, "sku.title")}</dt>
          <dd>{item.skuId}</dd>
          <dt className="font-medium text-slate-600">{t(locale, "catalog.resultsTitle")}</dt>
          <dd>{[item.categoryName, item.licenseType, item.uom].filter(Boolean).join(" · ")}</dd>
        </dl>
        {item.attributes && Object.keys(item.attributes).length > 0 ? (
          <div className="mt-3">
            <h3 className="text-sm font-semibold text-slate-700">{t(locale, "catalog.attributes")}</h3>
            <ul className="mt-1 flex flex-wrap gap-2 text-xs">
              {Object.entries(item.attributes).map(([code, value]) => (
                <li key={code} className="rounded-full border border-slate-300 px-2 py-0.5">
                  {`${code}=${value}`}
                </li>
              ))}
            </ul>
          </div>
        ) : null}
      </section>

      <form onSubmit={calculate} className="space-y-3 rounded-lg border border-slate-200 bg-white p-5">
        <div className="flex flex-wrap gap-4">
          <div className="flex flex-col gap-1">
            <label htmlFor="quantity" className="text-sm font-medium text-slate-800">
              {t(locale, "sku.quantity")}
            </label>
            <input
              id="quantity"
              name="quantity"
              type="number"
              min={1}
              value={quantity}
              onChange={(event) => setQuantity(event.target.value)}
              className="w-28 rounded-md border border-slate-300 px-3 py-2 text-sm"
            />
          </div>
          <div className="flex flex-col gap-1">
            <label htmlFor="termMonths" className="text-sm font-medium text-slate-800">
              {t(locale, "sku.termMonths")}
            </label>
            <input
              id="termMonths"
              name="termMonths"
              type="number"
              min={1}
              value={termMonths}
              onChange={(event) => setTermMonths(event.target.value)}
              className="w-40 rounded-md border border-slate-300 px-3 py-2 text-sm"
            />
          </div>
        </div>
        <button
          type="submit"
          disabled={calculating}
          className="rounded-md bg-blue-700 px-3 py-2 text-sm font-medium text-white disabled:opacity-50"
        >
          {calculating ? t(locale, "sku.calculating") : t(locale, "sku.calculate")}
        </button>
      </form>

      {priceProblem ? <ProblemAlert problem={priceProblem} locale={locale} /> : null}

      {calculation ? (
        <section aria-label={t(locale, "sku.priceTitle")} className="space-y-4 rounded-lg border border-slate-200 bg-white p-5">
          <h2 className="text-lg font-semibold text-slate-900">{t(locale, "sku.priceTitle")}</h2>
          <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-1 text-sm">
            <dt className="font-medium text-slate-600">{t(locale, "sku.basePrice")}</dt>
            <dd data-testid="base-price">{formatMoney(calculation.basePrice, currency, locale)}</dd>
            <dt className="font-medium text-slate-600">{t(locale, "sku.discount")}</dt>
            <dd data-testid="discount-total">{formatMoney(calculation.discountTotal, currency, locale)}</dd>
            <dt className="font-medium text-slate-600">{t(locale, "sku.finalPrice")}</dt>
            <dd className="text-base font-semibold">
              <data data-testid="final-price" value={calculation.finalPrice ?? ""}>
                {formatMoney(calculation.finalPrice, currency, locale)}
              </data>
            </dd>
            <dt className="font-medium text-slate-600">{t(locale, "sku.validUntil")}</dt>
            <dd data-testid="valid-until">{formatValidUntil(calculation.validUntil, locale)}</dd>
          </dl>
          {calculation.requiresApproval ? (
            <p data-testid="approval-required" className="rounded-md border border-amber-300 bg-amber-50 p-3 text-sm text-amber-900">
              {t(locale, "sku.approvalRequired", { id: calculation.approvalId ?? "-" })}
            </p>
          ) : null}
          <div>
            <h3 className="text-sm font-semibold text-slate-700">{t(locale, "sku.breakdown")}</h3>
            <table className="mt-2 w-full border-collapse text-left text-xs">
              <caption className="sr-only">{t(locale, "sku.breakdown")}</caption>
              <thead>
                <tr className="border-b border-slate-200">
                  <th scope="col" className="py-1 pr-2">{t(locale, "sku.columnStep")}</th>
                  <th scope="col" className="py-1 pr-2">{t(locale, "sku.columnLabel")}</th>
                  <th scope="col" className="py-1 pr-2">{t(locale, "sku.columnResult")}</th>
                  <th scope="col" className="py-1">{t(locale, "sku.columnDetail")}</th>
                </tr>
              </thead>
              <tbody>
                {breakdown.map((step) => (
                  <tr key={`${step.step}-${step.code}`} className="border-b border-slate-100 align-top">
                    <td className="py-1 pr-2">{step.step}</td>
                    <td className="py-1 pr-2">{step.label}</td>
                    <td className="py-1 pr-2">
                      {step.code === "BASE_PRICE" || step.code === "ROUNDING" ? (
                        formatMoney(step.result, currency, locale)
                      ) : (
                        step.result
                      )}
                    </td>
                    <td className="py-1 text-slate-600">
                      {step.rate ? `${formatPercentLabel(step.rate)} · ` : ""}
                      {step.detail}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <p className="text-xs text-slate-500">{t(locale, "sku.notRecalculated")}</p>
        </section>
      ) : null}
    </div>
  );
}
