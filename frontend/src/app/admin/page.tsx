import { SectionPlaceholder } from "@/components/SectionPlaceholder";
import { requestLocale } from "@/lib/locale";

export const dynamic = "force-dynamic";

export default async function AdminPage() {
  const locale = await requestLocale();
  return <SectionPlaceholder section="admin" locale={locale} />;
}
