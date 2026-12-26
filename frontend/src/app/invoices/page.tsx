import { SectionPlaceholder } from "@/components/SectionPlaceholder";
import { requestLocale } from "@/lib/locale";

export const dynamic = "force-dynamic";

export default async function InvoicesPage() {
  const locale = await requestLocale();
  return <SectionPlaceholder section="invoices" locale={locale} />;
}
