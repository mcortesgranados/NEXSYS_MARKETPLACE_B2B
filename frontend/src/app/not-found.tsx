import Link from "next/link";

export default function NotFound() {
  return (
    <main className="mx-auto max-w-md px-6 py-16">
      <h1 className="text-xl font-semibold">La página no existe</h1>
      <p className="mt-2 text-sm text-slate-600">Revisa la dirección o vuelve al inicio del portal.</p>
      <Link href="/" className="mt-6 inline-block rounded-md bg-blue-700 px-4 py-2 text-sm font-semibold text-white">
        Ir al inicio
      </Link>
    </main>
  );
}
