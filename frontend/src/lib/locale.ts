import { cookies, headers } from "next/headers";
import { LOCALE_COOKIE } from "@/lib/auth/session";
import { normalizeLocale, resolveLocale, type Locale } from "@/lib/i18n";

/** Idioma de la peticion: cookie `nexsys_locale` y, si no esta, `Accept-Language`. */
export async function requestLocale(): Promise<Locale> {
  const store = await cookies();
  const fromCookie = normalizeLocale(store.get(LOCALE_COOKIE)?.value);
  if (fromCookie) {
    return fromCookie;
  }
  return resolveLocale((await headers()).get("accept-language"));
}
