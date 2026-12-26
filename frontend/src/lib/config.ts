/**
 * Configuracion del servidor del portal (nunca se expone al navegador: sin prefijo NEXT_PUBLIC_).
 * `NEXSYS_AUTH_MODE=oidc` (produccion) usa Authorization Code + PKCE contra el IdP; `local` canjea
 * un token al emisor de pruebas del backend (`POST /api/v1/auth/local-token`), solo para demo.
 */

export const API_BASE_URL = (process.env.NEXSYS_API_BASE_URL ?? "http://localhost:8080").replace(/\/+$/u, "");

export const PORTAL_URL = (process.env.NEXSYS_PORTAL_URL ?? "http://localhost:3000").replace(/\/+$/u, "");

export type AuthMode = "oidc" | "local";

export function authMode(): AuthMode {
  return process.env.NEXSYS_AUTH_MODE === "local" ? "local" : "oidc";
}

export function oidcSettings() {
  return {
    issuer: process.env.NEXSYS_OIDC_ISSUER ?? "",
    clientId: process.env.NEXSYS_OIDC_CLIENT_ID ?? "nexsys-portal",
    scope: process.env.NEXSYS_OIDC_SCOPE ?? "openid profile email",
    redirectUri: `${PORTAL_URL}/api/auth/callback`
  };
}

/** Valores de relleno del formulario de acceso local (solo demo; no son secretos). */
export function localDemoDefaults() {
  return {
    tenantId: process.env.NEXSYS_DEMO_TENANT_ID ?? "",
    subject: process.env.NEXSYS_DEMO_SUBJECT ?? "",
    roles: process.env.NEXSYS_DEMO_ROLES ?? "ADMIN"
  };
}
