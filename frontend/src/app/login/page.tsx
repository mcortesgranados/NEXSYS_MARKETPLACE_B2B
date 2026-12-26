import { redirect } from "next/navigation";
import { LocalLoginForm } from "@/components/LocalLoginForm";
import { getMeOrNull } from "@/lib/api/me";
import { authMode, localDemoDefaults } from "@/lib/config";
import { t } from "@/lib/i18n";
import { requestLocale } from "@/lib/locale";

export const dynamic = "force-dynamic";

/** `/login` (11 §4): con sesion valida va al inicio; sin ella, OIDC PKCE o acceso local de demo. */
export default async function LoginPage() {
  const me = await getMeOrNull();
  if (me) {
    redirect("/");
  }
  const locale = await requestLocale();
  const local = authMode() === "local";
  return (
    <main className="mx-auto flex min-h-screen max-w-md flex-col justify-center px-6 py-12">
      <p className="text-sm font-medium uppercase tracking-wide text-blue-700">{t(locale, "app.tagline")}</p>
      <h1 className="mt-1 text-2xl font-semibold">{t(locale, "login.title")}</h1>
      <p className="mt-1 text-sm text-slate-600">{t(locale, "login.subtitle")}</p>

      {local ? (
        <section className="mt-6" aria-labelledby="local-login-title">
          <h2 id="local-login-title" className="text-base font-semibold">
            {t(locale, "login.localTitle")}
          </h2>
          <p className="mt-1 text-xs text-slate-600">{t(locale, "login.localHint")}</p>
          <LocalLoginForm locale={locale} defaults={localDemoDefaults()} />
        </section>
      ) : (
        <a
          href="/api/auth/login"
          className="mt-6 inline-flex w-fit items-center rounded-md bg-blue-700 px-4 py-2 text-sm font-semibold text-white hover:bg-blue-800"
        >
          {t(locale, "login.oidcAction")}
        </a>
      )}
    </main>
  );
}
