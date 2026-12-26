import Link from "next/link";
import type { Me } from "@/lib/api/me";
import { t, type Locale } from "@/lib/i18n";
import { visibleNav } from "@/lib/nav";

/** Cabecera del portal: nombre, navegacion por rol y cierre de sesion (POST al Route Handler). */
export function PortalHeader({ me, locale }: { me: Me; locale: Locale }) {
  const items = visibleNav(me);
  return (
    <header className="border-b border-slate-200 bg-white">
      <div className="mx-auto flex max-w-5xl flex-wrap items-center justify-between gap-4 px-6 py-4">
        <Link href="/" className="text-base font-semibold text-slate-900">
          {t(locale, "app.name")}
        </Link>
        <nav aria-label={t(locale, "app.tagline")} className="flex flex-wrap items-center gap-4 text-sm">
          {items.map((item) => (
            <Link key={item.section} href={item.href} className="text-slate-700 hover:text-blue-700 hover:underline">
              {t(locale, item.labelKey)}
            </Link>
          ))}
          <form action="/api/auth/logout" method="post">
            <button
              type="submit"
              className="rounded-md border border-slate-300 px-3 py-1.5 text-sm text-slate-700 hover:bg-slate-100"
            >
              {t(locale, "nav.signOut")}
            </button>
          </form>
        </nav>
      </div>
    </header>
  );
}
