import { redirect } from "next/navigation";
import { PortalHeader } from "@/components/PortalHeader";
import { InvoiceDetail } from "@/components/invoices/InvoiceDetail";
import { getMeOrNull } from "@/lib/api/me";
import { t } from "@/lib/i18n";
import { requestLocale } from "@/lib/locale";

export const dynamic = "force-dynamic";

type Props = {
  params: Promise<{ id: string }>;
};

/** Detalle de una factura (FE-06): requiere sesion; los roles deciden que acciones se ofrecen. */
export default async function InvoiceDetailPage({ params }: Props) {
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
        <h1 className="text-2xl font-semibold">{t(locale, "invoice.detailTitle", { number: id.slice(0, 8) })}</h1>
        <InvoiceDetail locale={locale} invoiceId={id} roles={roles} />
      </main>
    </>
  );
}
