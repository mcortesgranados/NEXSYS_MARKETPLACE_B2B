"use client";

import { useRouter } from "next/navigation";
import { useState, type FormEvent } from "react";
import { ProblemAlert } from "@/components/ProblemAlert";
import { t, type Locale } from "@/lib/i18n";
import { parseProblem, type ProblemDetail } from "@/lib/problem";

type Props = {
  locale: Locale;
  defaults: { tenantId: string; subject: string; roles: string };
};

/**
 * Formulario de acceso local (solo con NEXSYS_AUTH_MODE=local): pide al Route Handler que canjee un
 * token del emisor de pruebas y, si responde ProblemDetail (p. ej. 401 UNAUTHENTICATED), lo muestra
 * con su code y su correlationId.
 */
export function LocalLoginForm({ locale, defaults }: Props) {
  const router = useRouter();
  const [problem, setProblem] = useState<ProblemDetail | null>(null);
  const [pending, setPending] = useState(false);

  async function onSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setPending(true);
    setProblem(null);
    const data = new FormData(event.currentTarget);
    const roles = String(data.get("roles") ?? "")
      .split(",")
      .map((role) => role.trim())
      .filter((role) => role.length > 0);
    try {
      const response = await fetch("/api/auth/local", {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({
          tenantId: String(data.get("tenantId") ?? ""),
          subject: String(data.get("subject") ?? ""),
          roles
        })
      });
      if (response.ok) {
        router.replace("/");
        router.refresh();
        return;
      }
      setProblem(parseProblem(response.status, await response.json().catch(() => undefined)));
    } catch {
      setProblem({ title: "Network", status: 0, code: "INTERNAL_ERROR" });
    } finally {
      setPending(false);
    }
  }

  return (
    <form onSubmit={onSubmit} className="mt-6 space-y-4" aria-label={t(locale, "login.localTitle")}>
      {problem ? <ProblemAlert problem={problem} locale={locale} /> : null}
      <div>
        <label htmlFor="tenantId" className="block text-sm font-medium">
          {t(locale, "login.tenantId")}
        </label>
        <input
          id="tenantId"
          name="tenantId"
          type="text"
          required
          defaultValue={defaults.tenantId}
          autoComplete="off"
          className="mt-1 w-full rounded-md border border-slate-300 px-3 py-2 font-mono text-sm"
        />
      </div>
      <div>
        <label htmlFor="subject" className="block text-sm font-medium">
          {t(locale, "login.subject")}
        </label>
        <input
          id="subject"
          name="subject"
          type="text"
          required
          defaultValue={defaults.subject}
          autoComplete="username"
          className="mt-1 w-full rounded-md border border-slate-300 px-3 py-2 text-sm"
        />
      </div>
      <div>
        <label htmlFor="roles" className="block text-sm font-medium">
          {t(locale, "login.roles")}
        </label>
        <input
          id="roles"
          name="roles"
          type="text"
          defaultValue={defaults.roles}
          autoComplete="off"
          className="mt-1 w-full rounded-md border border-slate-300 px-3 py-2 text-sm"
        />
      </div>
      <button
        type="submit"
        disabled={pending}
        className="rounded-md bg-blue-700 px-4 py-2 text-sm font-semibold text-white hover:bg-blue-800 disabled:opacity-60"
      >
        {t(locale, "login.localAction")}
      </button>
    </form>
  );
}
