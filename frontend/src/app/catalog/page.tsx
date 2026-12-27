import { redirect } from "next/navigation";
import { PortalHeader } from "@/components/PortalHeader";
import { CatalogSearch } from "@/components/catalog/CatalogSearch";
import { getMeOrNull } from "@/lib/api/me";
import { t } from "@/lib/i18n";
import { requestLocale } from "@/lib/locale";

export const dynamic = "force-dynamic";

type Props = {
  searchParams: Promise<{ partnerId?: string }>;
};

/** Catalogo del portal (FE-02): requiere sesion y delega la busqueda en el componente cliente. */
export default async function CatalogPage({ searchParams }: Props) {
  const me = await getMeOrNull();
  if (!me) {
    redirect("/login");
  }
  const locale = await requestLocale();
  const { partnerId } = await searchParams;
  return (
    <>
      <PortalHeader me={me} locale={locale} />
      <main className="mx-auto max-w-5xl px-6 py-10">
        <h1 className="text-2xl font-semibold">{t(locale, "catalog.title")}</h1>
        <p className="mt-1 text-sm text-slate-600">{t(locale, "catalog.subtitle")}</p>
        <CatalogSearch locale={locale} partnerId={partnerId ?? ""} />
      </main>
    </>
  );
}
