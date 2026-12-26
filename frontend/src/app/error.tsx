"use client";

import { useEffect } from "react";

/** Frontera de error de las rutas (11 §4): muestra la referencia (`digest`) y permite reintentar. */
export default function GlobalError({ error, reset }: { error: Error & { digest?: string }; reset: () => void }) {
  useEffect(() => {
    console.error("[portal] error de ruta", error.digest ?? error.message);
  }, [error]);

  return (
    <main className="mx-auto max-w-md px-6 py-16">
      <h1 className="text-xl font-semibold">No se pudo cargar la pantalla</h1>
      <p className="mt-2 text-sm text-slate-600">
        Vuelve a intentarlo. Si el problema sigue, comparte esta referencia con soporte.
      </p>
      {error.digest ? (
        <p className="mt-2 text-xs text-slate-500">
          Referencia: <code>{error.digest}</code>
        </p>
      ) : null}
      <button
        type="button"
        onClick={reset}
        className="mt-6 rounded-md bg-blue-700 px-4 py-2 text-sm font-semibold text-white hover:bg-blue-800"
      >
        Reintentar
      </button>
    </main>
  );
}
