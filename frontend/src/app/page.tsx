import Link from "next/link";
import { redirect } from "next/navigation";
import { PortalHeader } from "@/components/PortalHeader";
import { getMeOrNull } from "@/lib/api/me";
import { t } from "@/lib/i18n";
import { requestLocale } from "@/lib/locale";
import { visibleNav } from "@/lib/nav";

export const dynamic = "force-dynamic";

/** Inicio (11 §4): accesos a catalogo, cotizaciones, ordenes y facturas segun el rol de `/me`. */
export default async function HomePage() {
  const me = await getMeOrNull();
  if (!me) {
    redirect("/login");
  }
  const locale = await requestLocale();
  const items = visibleNav(me);
  const displayName = me.displayName || me.email || me.subject || "";
  const roles = me.roles ?? [];
  return (
    <>
      <PortalHeader me={me} locale={locale} />
      <main className="mx-auto max-w-5xl px-6 py-10">
        <h1 className="text-2xl font-semibold">{t(locale, "home.title", { name: displayName })}</h1>
        <p className="mt-1 text-sm text-slate-600">
          {t(locale, "home.roles", { roles: roles.length > 0 ? roles.join(", ") : "-" })}
        </p>
        {items.length === 0 ? (
          <p className="mt-8 text-slate-700">{t(locale, "home.emptyNav")}</p>
        ) : (
          <ul className="mt-8 grid gap-4 sm:grid-cols-2">
            {items.map((item) => (
              <li key={item.section} className="rounded-lg border border-slate-200 bg-white p-5">
                <Link href={item.href} className="text-lg font-semibold text-blue-700 hover:underline">
                  {t(locale, item.labelKey)}
                </Link>
                <p className="mt-1 text-sm text-slate-600">{t(locale, item.descriptionKey)}</p>
              </li>
            ))}
          </ul>
        )}
      </main>
    </>
  );
}
