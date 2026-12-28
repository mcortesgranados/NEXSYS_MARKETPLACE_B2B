import { redirect } from "next/navigation";
import { PortalHeader } from "@/components/PortalHeader";
import { InvoiceList } from "@/components/invoices/InvoiceList";
import { getMeOrNull } from "@/lib/api/me";
import { t } from "@/lib/i18n";
import { requestLocale } from "@/lib/locale";

export const dynamic = "force-dynamic";

/** Listado de facturas del portal (FE-06): requiere sesion. */
export default async function InvoicesPage() {
  const me = await getMeOrNull();
  if (!me) {
    redirect("/login");
  }
  const locale = await requestLocale();
  return (
    <>
      <PortalHeader me={me} locale={locale} />
      <main className="mx-auto max-w-5xl px-6 py-10">
        <h1 className="text-2xl font-semibold">{t(locale, "invoice.title")}</h1>
        <p className="mt-1 text-sm text-slate-600">{t(locale, "invoice.subtitle")}</p>
        <InvoiceList locale={locale} />
      </main>
    </>
  );
}
