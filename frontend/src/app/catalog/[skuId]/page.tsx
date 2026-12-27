import Link from "next/link";
import { redirect } from "next/navigation";
import { PortalHeader } from "@/components/PortalHeader";
import { SkuDetail } from "@/components/catalog/SkuDetail";
import { getMeOrNull } from "@/lib/api/me";
import { t } from "@/lib/i18n";
import { requestLocale } from "@/lib/locale";

export const dynamic = "force-dynamic";

type Props = {
  params: Promise<{ skuId: string }>;
  searchParams: Promise<{ partnerId?: string }>;
};

/** Ficha de SKU (FE-02): exige sesion y muestra el SKU elegible con su precio explicable. */
export default async function SkuDetailPage({ params, searchParams }: Props) {
  const me = await getMeOrNull();
  if (!me) {
    redirect("/login");
  }
  const locale = await requestLocale();
  const { skuId } = await params;
  const { partnerId } = await searchParams;
  const partner = partnerId ?? "";
  return (
    <>
      <PortalHeader me={me} locale={locale} />
      <main className="mx-auto max-w-5xl px-6 py-10">
        <Link
          href={partner ? `/catalog?partnerId=${encodeURIComponent(partner)}` : "/catalog"}
          className="text-sm text-blue-700 hover:underline"
        >
          {t(locale, "sku.back")}
        </Link>
        <h1 className="mt-2 text-2xl font-semibold">{t(locale, "sku.title")}</h1>
        <SkuDetail locale={locale} skuId={skuId} partnerId={partner} />
      </main>
    </>
  );
}
