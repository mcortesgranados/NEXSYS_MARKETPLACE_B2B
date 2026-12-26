/**
 * i18n es/en del portal (11 §6 FE-01). Diccionarios planos con claves estables; `t` interpola
 * `{nombre}` y cae a espanol cuando falta la traduccion. El idioma sale de la cookie `nexsys_locale`
 * y, si no esta, de `Accept-Language`; nunca decide el formato de moneda ni de fecha (eso viene del
 * contrato de la orden, 11 §5.8).
 */

export type Locale = "es" | "en";

export const DEFAULT_LOCALE: Locale = "es";

const es = {
  "app.name": "Marketplace Nexsys",
  "app.tagline": "Portal del reseller",
  "nav.catalog": "Catálogo",
  "nav.quotes": "Cotizaciones",
  "nav.orders": "Órdenes",
  "nav.invoices": "Facturas",
  "nav.admin": "Administración",
  "nav.home": "Inicio",
  "nav.signOut": "Cerrar sesión",
  "login.title": "Iniciar sesión",
  "login.subtitle": "Entra con tu cuenta de la organización.",
  "login.oidcAction": "Continuar con el proveedor de identidad",
  "login.localTitle": "Acceso local de demostración",
  "login.localHint": "Modo local: el portal pide un token al emisor de pruebas del backend. No usar en producción.",
  "login.tenantId": "Tenant (UUID)",
  "login.subject": "Sujeto del usuario",
  "login.roles": "Roles (separados por coma)",
  "login.localAction": "Entrar",
  "login.failed": "No se pudo iniciar sesión: {reason}",
  "home.title": "Hola, {name}",
  "home.roles": "Tus roles en este tenant: {roles}",
  "home.emptyNav": "Tu rol todavía no tiene pantallas habilitadas en este corte del portal.",
  "home.sectionCatalog": "Explora productos autorizados para tu partner.",
  "home.sectionQuotes": "Cotizaciones y versiones.",
  "home.sectionOrders": "Órdenes y su línea de tiempo de estados.",
  "home.sectionInvoices": "Facturas y notas crédito.",
  "home.sectionAdmin": "Usuarios, políticas y auditoría del tenant.",
  "home.sectionPending": "La pantalla de {section} llega en {deliverable}.",
  "problem.title": "No se pudo completar la acción",
  "problem.code": "Código",
  "problem.correlationId": "Referencia para soporte (correlationId)",
  "problem.UNAUTHENTICATED": "Tu sesión no es válida o expiró. Vuelve a iniciar sesión.",
  "problem.FORBIDDEN": "Tu rol no tiene permiso para esta acción.",
  "problem.NOT_AUTHORIZED": "Una política de la organización deniega esta acción.",
  "problem.NOT_FOUND": "El recurso no existe o no está a tu alcance.",
  "problem.VALIDATION_FAILED": "Revisa los datos ingresados.",
  "problem.IDEMPOTENCY_IN_PROGRESS": "La solicitud está en curso; espera un momento y reintenta.",
  "problem.IDEMPOTENCY_KEY_REUSED": "La solicitud cambió respecto a la original.",
  "problem.CONCURRENT_MODIFICATION": "Alguien más cambió el registro; recarga y reintenta.",
  "problem.TOO_MANY_REQUESTS": "Hiciste demasiadas solicitudes seguidas; espera {retryAfter} s.",
  "problem.DEFAULT": "Ocurrió un error inesperado. Comparte la referencia con soporte."
} as const;

type Key = keyof typeof es;

const en: Record<Key, string> = {
  "app.name": "Nexsys Marketplace",
  "app.tagline": "Reseller portal",
  "nav.catalog": "Catalog",
  "nav.quotes": "Quotes",
  "nav.orders": "Orders",
  "nav.invoices": "Invoices",
  "nav.admin": "Administration",
  "nav.home": "Home",
  "nav.signOut": "Sign out",
  "login.title": "Sign in",
  "login.subtitle": "Sign in with your organization account.",
  "login.oidcAction": "Continue with the identity provider",
  "login.localTitle": "Local demo sign-in",
  "login.localHint": "Local mode: the portal requests a token from the backend test issuer. Never use in production.",
  "login.tenantId": "Tenant (UUID)",
  "login.subject": "User subject",
  "login.roles": "Roles (comma separated)",
  "login.localAction": "Sign in",
  "login.failed": "Sign-in failed: {reason}",
  "home.title": "Hello, {name}",
  "home.roles": "Your roles in this tenant: {roles}",
  "home.emptyNav": "Your role has no screens enabled yet in this slice of the portal.",
  "home.sectionCatalog": "Browse products authorized for your partner.",
  "home.sectionQuotes": "Quotes and their versions.",
  "home.sectionOrders": "Orders and their status timeline.",
  "home.sectionInvoices": "Invoices and credit notes.",
  "home.sectionAdmin": "Tenant users, policies and audit trail.",
  "home.sectionPending": "The {section} screen arrives in {deliverable}.",
  "problem.title": "The action could not be completed",
  "problem.code": "Code",
  "problem.correlationId": "Support reference (correlationId)",
  "problem.UNAUTHENTICATED": "Your session is not valid or expired. Please sign in again.",
  "problem.FORBIDDEN": "Your role is not allowed to perform this action.",
  "problem.NOT_AUTHORIZED": "An organization policy denies this action.",
  "problem.NOT_FOUND": "The resource does not exist or is out of your reach.",
  "problem.VALIDATION_FAILED": "Check the submitted values.",
  "problem.IDEMPOTENCY_IN_PROGRESS": "The request is in progress; wait a moment and retry.",
  "problem.IDEMPOTENCY_KEY_REUSED": "The request changed compared to the original one.",
  "problem.CONCURRENT_MODIFICATION": "Someone else changed the record; reload and retry.",
  "problem.TOO_MANY_REQUESTS": "Too many requests in a row; wait {retryAfter} s.",
  "problem.DEFAULT": "An unexpected error happened. Share the reference with support."
};

const dictionaries: Record<Locale, Record<Key, string>> = { es, en };

export function normalizeLocale(value: string | undefined | null): Locale | null {
  if (!value) {
    return null;
  }
  const lower = value.trim().toLowerCase();
  if (lower.startsWith("en")) {
    return "en";
  }
  if (lower.startsWith("es")) {
    return "es";
  }
  return null;
}

export function resolveLocale(acceptLanguage: string | undefined | null): Locale {
  if (!acceptLanguage) {
    return DEFAULT_LOCALE;
  }
  const preferred = acceptLanguage
    .split(",")
    .map((part) => part.split(";")[0]?.trim())
    .map((tag) => normalizeLocale(tag))
    .find((locale): locale is Locale => locale !== null);
  return preferred ?? DEFAULT_LOCALE;
}

export function t(locale: Locale, key: Key, vars?: Record<string, string | number>): string {
  const template = dictionaries[locale][key] ?? dictionaries[DEFAULT_LOCALE][key] ?? key;
  if (!vars) {
    return template;
  }
  return template.replace(/\{(\w+)\}/gu, (_match, name: string) =>
    name in vars ? String(vars[name]) : `{${name}}`
  );
}

/** Clave i18n de un `code` de ProblemDetail: se traduce por codigo, nunca por el texto del API (11 §3). */
export function problemKey(code: string | undefined | null): Key {
  if (code && `problem.${code}` in es) {
    return `problem.${code}` as Key;
  }
  return "problem.DEFAULT";
}

export type I18nKey = Key;
