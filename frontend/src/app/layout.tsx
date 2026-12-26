import type { Metadata } from "next";
import type { ReactNode } from "react";
import "./globals.css";
import { QueryProvider } from "@/components/QueryProvider";
import { requestLocale } from "@/lib/locale";

export const metadata: Metadata = {
  title: "Marketplace Nexsys",
  description: "Portal del reseller del Marketplace B2B de Nexsys"
};

export default async function RootLayout({ children }: { children: ReactNode }) {
  const locale = await requestLocale();
  return (
    <html lang={locale}>
      <body className="min-h-screen bg-slate-50 text-slate-900 antialiased">
        <QueryProvider>{children}</QueryProvider>
      </body>
    </html>
  );
}
