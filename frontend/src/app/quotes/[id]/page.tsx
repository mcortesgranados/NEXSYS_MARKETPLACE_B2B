import { redirect } from "next/navigation";
import { PortalHeader } from "@/components/PortalHeader";
import { QuoteDetail } from "@/components/quotes/QuoteDetail";
import { getMeOrNull } from "@/lib/api/me";
import { t } from "@/lib/i18n";
import { requestLocale } from "@/lib/locale";

export const dynamic = "force-dynamic";

type Props = {
  params: Promise<{ id: string }>;
};

/** Detalle de una cotizacion (FE-04): requiere sesion; los roles deciden que acciones se ofrecen. */
export default async function QuoteDetailPage({ params }: Props) {
  const me = await getMeOrNull();
  if (!me) {
    redirect("/login");
  }
  const locale = await requestLocale();
  const { id } = await params;
  const roles = me.roles ?? [];
  return (
    <>
      <PortalHeader me={me} locale={locale} />
      <main className="mx-auto max-w-5xl px-6 py-10">
        <h1 className="text-2xl font-semibold">{t(locale, "quote.detailTitle", { number: id.slice(0, 8) })}</h1>
        <QuoteDetail locale={locale} quoteId={id} roles={roles} />
      </main>
    </>
  );
}
