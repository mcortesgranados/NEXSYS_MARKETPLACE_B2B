import { redirect } from "next/navigation";
import { getMeOrNull } from "@/lib/api/me";
import { t, type Locale } from "@/lib/i18n";
import type { PortalSection } from "@/lib/nav";
import { PortalHeader } from "@/components/PortalHeader";

export const SECTION_DELIVERY: Readonly<Record<PortalSection, string>> = {
  catalog: "FE-02",
  quotes: "FE-04",
  orders: "FE-05",
  invoices: "FE-06",
  admin: "FE-07"
};

/**
 * Placeholder de una seccion del portal (FE-01): exige sesion, pinta la cabecera con el rol y dice
 * en que paquete llega la pantalla. Evita enlaces muertos en la navegacion por rol.
 */
export async function SectionPlaceholder({ section, locale }: { section: PortalSection; locale: Locale }) {
  const me = await getMeOrNull();
  if (!me) {
    redirect("/login");
  }
  return (
    <>
      <PortalHeader me={me} locale={locale} />
      <main className="mx-auto max-w-5xl px-6 py-10">
        <h1 className="text-2xl font-semibold">{t(locale, `nav.${section}`)}</h1>
        <p className="mt-2 text-slate-700">
          {t(locale, "home.sectionPending", {
            section: t(locale, `nav.${section}`),
            deliverable: SECTION_DELIVERY[section]
          })}
        </p>
      </main>
    </>
  );
}
