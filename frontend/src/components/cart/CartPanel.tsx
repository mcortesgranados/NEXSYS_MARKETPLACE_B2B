"use client";

import { useRouter } from "next/navigation";
import { useState, type FormEvent } from "react";
import { ProblemAlert } from "@/components/ProblemAlert";
import { fetchApi } from "@/lib/api/client";
import type { CartResponse, CreateCartRequest, QuoteResponse } from "@/lib/api/types";
import { formatMoney, formatValidUntil } from "@/lib/catalog/format";
import { t, type Locale } from "@/lib/i18n";
import { isProblemError, type ProblemDetail } from "@/lib/problem";

const FALLBACK: ProblemDetail = { title: "Error", status: 500, code: "INTERNAL_ERROR" };

type Props = { locale: Locale; initialPartnerId?: string };

/** Carrito del portal (FE-03): crear carrito, agregar/quitar lineas, recalcular y crear la cotizacion. */
export function CartPanel({ locale, initialPartnerId = "" }: Props) {
  const router = useRouter();
  const [partnerDraft, setPartnerDraft] = useState(initialPartnerId);
  const [currency, setCurrency] = useState("COP");
  const [cart, setCart] = useState<CartResponse | null>(null);
  const [problem, setProblem] = useState<ProblemDetail | null>(null);
  const [busy, setBusy] = useState(false);
  const [skuDraft, setSkuDraft] = useState("");
  const [quantityDraft, setQuantityDraft] = useState("1");
  const [termDraft, setTermDraft] = useState("");

  async function run(action: () => Promise<void>) {
    setBusy(true);
    setProblem(null);
    try {
      await action();
    } catch (error: unknown) {
      setProblem(isProblemError(error) ? error.problem : FALLBACK);
    } finally {
      setBusy(false);
    }
  }

  async function createCart(event: FormEvent) {
    event.preventDefault();
    const partnerId = partnerDraft.trim();
    if (!partnerId) {
      return;
    }
    await run(async () => {
      const body: CreateCartRequest = { partnerId, currency };
      setCart(await fetchApi<CartResponse>("/carts", jsonPost(body)));
    });
  }

  async function addLine(event: FormEvent) {
    event.preventDefault();
    if (!cart?.id || !skuDraft.trim()) {
      return;
    }
    await run(async () => {
      const term = termDraft.trim();
      const body = {
        skuId: skuDraft.trim(),
        quantity: Number(quantityDraft) || 1,
        termMonths: term ? Number(term) : undefined
      };
      setCart(await fetchApi<CartResponse>(`/carts/${cart.id}/lines`, jsonPost(body)));
    });
  }

  async function removeLine(lineId: string | undefined) {
    if (!cart?.id || !lineId || busy) {
      return;
    }
    await run(async () => {
      setCart(await fetchApi<CartResponse>(`/carts/${cart.id}/lines/${lineId}`, { method: "DELETE" }));
    });
  }

  async function recalculate() {
    if (!cart?.id || busy) {
      return;
    }
    await run(async () => {
      setCart(await fetchApi<CartResponse>(`/carts/${cart.id}/recalculate`, { method: "POST" }));
    });
  }

  async function createQuote() {
    if (!cart?.id || busy) {
      return;
    }
    await run(async () => {
      const quote = await fetchApi<QuoteResponse>("/quotes", jsonPost({ cartId: cart.id }));
      if (quote.id) {
        router.push(`/quotes/${quote.id}`);
      }
    });
  }

  const lines = cart?.lines ?? [];
  const repriced = lines.some((line) => line.repriced);

  if (!cart?.id) {
    return (
      <section className="mt-6 space-y-3">
        <form onSubmit={createCart} className="flex flex-wrap items-end gap-3">
          <label className="text-sm" htmlFor="cart-partner">
            {t(locale, "cart.partnerLabel")}
          </label>
          <input
            id="cart-partner"
            className="rounded border px-2 py-1 font-mono text-sm"
            value={partnerDraft}
            onChange={(event) => setPartnerDraft(event.target.value)}
            placeholder="00000000-0000-4000-8000-000000000000"
          />
          <label className="text-sm" htmlFor="cart-currency">
            {t(locale, "cart.currencyLabel")}
          </label>
          <input
            id="cart-currency"
            className="w-20 rounded border px-2 py-1 text-sm uppercase"
            value={currency}
            maxLength={3}
            onChange={(event) => setCurrency(event.target.value.toUpperCase())}
          />
          <button type="submit" disabled={busy} className="rounded bg-slate-900 px-3 py-1 text-sm text-white">
            {busy ? t(locale, "cart.creating") : t(locale, "cart.create")}
          </button>
        </form>
        {problem ? <ProblemAlert problem={problem} locale={locale} /> : null}
      </section>
    );
  }

  return (
    <section className="mt-6 space-y-5">
      <div className="rounded border p-3 text-sm">
        <p className="font-medium">{t(locale, "cart.current", { id: cart.id })}</p>
        <p>
          {t(locale, "cart.statusLabel")}: <span data-testid="cart-status">{cart.status}</span> ·{" "}
          {t(locale, "cart.expiresAt")}: <span data-testid="cart-expires">{formatValidUntil(cart.expiresAt, locale)}</span>
        </p>
      </div>

      {problem ? <ProblemAlert problem={problem} locale={locale} /> : null}

      <div>
        <h2 className="text-lg font-semibold">{t(locale, "cart.linesTitle")}</h2>
        {lines.length === 0 ? (
          <p className="mt-2 text-sm text-slate-600">{t(locale, "cart.empty")}</p>
        ) : (
          <table className="mt-2 w-full text-left text-sm">
            <thead>
              <tr className="border-b">
                <th>{t(locale, "cart.columnSku")}</th>
                <th>{t(locale, "cart.columnQuantity")}</th>
                <th>{t(locale, "cart.columnTerm")}</th>
                <th>{t(locale, "cart.columnUnit")}</th>
                <th>{t(locale, "cart.columnTotal")}</th>
                <th>{t(locale, "cart.columnValidUntil")}</th>
                <th>{t(locale, "cart.columnStatus")}</th>
                <th>{t(locale, "cart.columnActions")}</th>
              </tr>
            </thead>
            <tbody>
              {lines.map((line) => (
                <tr key={line.id} className="border-b align-top" data-testid="cart-line">
                  <td className="font-mono text-xs">{line.skuId}</td>
                  <td>{line.quantity}</td>
                  <td>{line.termMonths ?? "—"}</td>
                  <td>
                    <data value={line.unitPrice}>{formatMoney(line.unitPrice, cart.currency ?? "COP", locale)}</data>
                  </td>
                  <td>
                    <data value={line.finalPrice} data-testid="line-total">
                      {formatMoney(line.finalPrice, cart.currency ?? "COP", locale)}
                    </data>
                  </td>
                  <td>{formatValidUntil(line.priceValidUntil, locale)}</td>
                  <td data-testid="line-status">
                    {line.status === "PRICE_EXPIRED" ? t(locale, "cart.priceExpired") : t(locale, "cart.priceOk")}
                  </td>
                  <td>
                    <button
                      type="button"
                      disabled={busy}
                      onClick={() => removeLine(line.id)}
                      className="rounded border px-2 py-1 text-xs"
                    >
                      {t(locale, "cart.remove")}
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
        {repriced ? (
          <p role="status" className="mt-2 text-sm text-amber-700">
            {t(locale, "cart.repricedNotice")}
          </p>
        ) : null}
      </div>

      <form onSubmit={addLine} className="flex flex-wrap items-end gap-3">
        <label className="text-sm" htmlFor="cart-sku">
          {t(locale, "cart.skuLabel")}
        </label>
        <input
          id="cart-sku"
          className="rounded border px-2 py-1 font-mono text-sm"
          value={skuDraft}
          onChange={(event) => setSkuDraft(event.target.value)}
        />
        <label className="text-sm" htmlFor="cart-quantity">
          {t(locale, "cart.quantityLabel")}
        </label>
        <input
          id="cart-quantity"
          type="number"
          min={1}
          className="w-20 rounded border px-2 py-1 text-sm"
          value={quantityDraft}
          onChange={(event) => setQuantityDraft(event.target.value)}
        />
        <label className="text-sm" htmlFor="cart-term">
          {t(locale, "cart.termLabel")}
        </label>
        <input
          id="cart-term"
          type="number"
          min={1}
          className="w-24 rounded border px-2 py-1 text-sm"
          value={termDraft}
          onChange={(event) => setTermDraft(event.target.value)}
        />
        <button type="submit" disabled={busy} className="rounded bg-slate-900 px-3 py-1 text-sm text-white">
          {busy ? t(locale, "cart.adding") : t(locale, "cart.addLine")}
        </button>
      </form>

      <div className="flex flex-wrap gap-3">
        <button type="button" disabled={busy} onClick={recalculate} className="rounded border px-3 py-1 text-sm">
          {busy ? t(locale, "cart.recalculating") : t(locale, "cart.recalculate")}
        </button>
        <button
          type="button"
          disabled={busy || lines.length === 0}
          onClick={createQuote}
          className="rounded bg-slate-900 px-3 py-1 text-sm text-white"
        >
          {busy ? t(locale, "cart.creatingQuote") : t(locale, "cart.createQuote")}
        </button>
      </div>
    </section>
  );
}

function jsonPost(body: unknown): RequestInit {
  return { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify(body) };
}
