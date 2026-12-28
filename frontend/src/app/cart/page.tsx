import { redirect } from "next/navigation";
import { PortalHeader } from "@/components/PortalHeader";
import { CartPanel } from "@/components/cart/CartPanel";
import { getMeOrNull } from "@/lib/api/me";
import { t } from "@/lib/i18n";
import { requestLocale } from "@/lib/locale";

export const dynamic = "force-dynamic";

type Props = {
  searchParams: Promise<{ partnerId?: string }>;
};

/** Carrito del portal (FE-03): requiere sesion; el partner puede llegar desde el catalogo. */
export default async function CartPage({ searchParams }: Props) {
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
        <h1 className="text-2xl font-semibold">{t(locale, "cart.title")}</h1>
        <p className="mt-1 text-sm text-slate-600">{t(locale, "cart.subtitle")}</p>
        <CartPanel locale={locale} initialPartnerId={partnerId ?? ""} />
      </main>
    </>
  );
}
