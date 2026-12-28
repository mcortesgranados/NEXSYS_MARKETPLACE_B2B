import { redirect } from "next/navigation";
import { PortalHeader } from "@/components/PortalHeader";
import { QuoteList } from "@/components/quotes/QuoteList";
import { getMeOrNull } from "@/lib/api/me";
import { t } from "@/lib/i18n";
import { requestLocale } from "@/lib/locale";

export const dynamic = "force-dynamic";

/** Listado de cotizaciones del portal (FE-04): requiere sesion. */
export default async function QuotesPage() {
  const me = await getMeOrNull();
  if (!me) {
    redirect("/login");
  }
  const locale = await requestLocale();
  return (
    <>
      <PortalHeader me={me} locale={locale} />
      <main className="mx-auto max-w-5xl px-6 py-10">
        <h1 className="text-2xl font-semibold">{t(locale, "quote.title")}</h1>
        <p className="mt-1 text-sm text-slate-600">{t(locale, "quote.subtitle")}</p>
        <QuoteList locale={locale} />
      </main>
    </>
  );
}
