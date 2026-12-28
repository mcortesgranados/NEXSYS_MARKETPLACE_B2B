/**
 * Formato de importes y fechas del catalogo (FE-02, 11 §5.1 y §5.8). El portal NO calcula: recibe
 * cadenas decimales del API (`finalPrice`, `basePrice`, `validUntil`) y solo las formatea con la moneda
 * del contrato y el idioma de la interfaz.
 */

import type { Locale } from "@/lib/i18n";

function intlLocale(locale: Locale): string {
  return locale === "es" ? "es-CO" : "en-US";
}

/**
 * Cantidad de decimales a mostrar segun el propio importe del API: los decimales significativos del
 * texto, con un minimo de 2 cuando el API envia al menos 2 (los importes de Pricing llegan con 2 o 4).
 * No usa los decimales por defecto de Intl porque ICU recorta COP a 0 y ocultaria los centavos.
 */
export function amountFractionDigits(amount: string): number {
  const dot = amount.indexOf(".");
  if (dot < 0) {
    return 0;
  }
  const raw = amount.slice(dot + 1).replace(/[^0-9]/gu, "");
  const significant = raw.replace(/0+$/u, "").length;
  return Math.max(significant, Math.min(raw.length, 2));
}

/** Formatea una cadena decimal del API con la moneda indicada; si no es numerica, la devuelve tal cual. */
export function formatMoney(amount: string | null | undefined, currency: string, locale: Locale): string {
  if (!amount) {
    return "";
  }
  const value = Number(amount);
  if (!Number.isFinite(value)) {
    return amount;
  }
  try {
    const digits = amountFractionDigits(amount);
    return new Intl.NumberFormat(intlLocale(locale), {
      style: "currency",
      currency,
      minimumFractionDigits: digits,
      maximumFractionDigits: digits
    }).format(value);
  } catch {
    return `${currency} ${amount}`;
  }
}
/**
 * Los importes de ordenes viajan como numero JSON (BigDecimal serializado sin comillas), mientras los
 * de catalogo y cotizacion viajan como cadena. `formatMoney` solo formatea cadenas: esto normaliza el
 * numero a texto sin tocar su valor (no se calcula ni se redondea en el cliente).
 */
export function toAmountString(value: string | number | null | undefined): string | undefined {
  if (value === null || value === undefined) {
    return undefined;
  }
  return typeof value === "number" ? String(value) : value;
}

/** Fecha de vigencia (`validUntil` ISO-8601) en formato corto y determinista (UTC). */
export function formatValidUntil(iso: string | null | undefined, locale: Locale): string {
  if (!iso) {
    return "";
  }
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) {
    return iso;
  }
  const formatted = new Intl.DateTimeFormat(intlLocale(locale), {
    dateStyle: "medium",
    timeStyle: "short",
    timeZone: "UTC"
  }).format(date);
  return `${formatted} UTC`;
}

/** Fecha sin hora (`dueAt`, `fxRateDate`: ISO "YYYY-MM-DD") en formato medio y determinista (UTC). */
export function formatDay(iso: string | null | undefined, locale: Locale): string {
  if (!iso) {
    return "";
  }
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) {
    return iso;
  }
  return new Intl.DateTimeFormat(intlLocale(locale), { dateStyle: "medium", timeZone: "UTC" }).format(date);
}

/** Porcentaje ya formateado por el API (p. ej. "19.0000") como texto simple con el simbolo %. */
export function formatPercentLabel(value: string | null | undefined): string {
  return value ? `${value} %` : "";
}
