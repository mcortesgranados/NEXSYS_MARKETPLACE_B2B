/**
 * Sesion del portal (11 §3): el access token vive en una cookie httpOnly/ Secure/ SameSite=Lax
 * que solo escriben los Route Handlers. El navegador nunca ve el JWT y nada se guarda en localStorage.
 */

export const SESSION_COOKIE = "nexsys_session";
export const OIDC_STATE_COOKIE = "nexsys_oidc";
export const LOCALE_COOKIE = "nexsys_locale";

/** Duracion de la cookie de estado OIDC (10 minutos). */
export const OIDC_STATE_TTL_SECONDS = 600;
/** Tope de vida de la sesion: 8 horas, aunque el token dure mas. */
export const SESSION_MAX_SECONDS = 8 * 60 * 60;

export type Session = {
  accessToken: string;
  expiresAt: number;
};

export type OidcState = {
  state: string;
  codeVerifier: string;
  returnTo: string;
};

export function cookieOptions(maxAgeSeconds: number) {
  return {
    httpOnly: true,
    sameSite: "lax" as const,
    secure: process.env.NODE_ENV === "production",
    path: "/",
    maxAge: maxAgeSeconds
  };
}

export function serializeSession(session: Session): string {
  return JSON.stringify({ accessToken: session.accessToken, expiresAt: session.expiresAt });
}

export function parseSession(raw: string | undefined | null, now: number = Date.now()): Session | null {
  if (!raw) {
    return null;
  }
  try {
    const parsed: unknown = JSON.parse(raw);
    if (typeof parsed !== "object" || parsed === null) {
      return null;
    }
    const candidate = parsed as Partial<Session>;
    if (typeof candidate.accessToken !== "string" || candidate.accessToken.length < 10) {
      return null;
    }
    if (typeof candidate.expiresAt !== "number" || candidate.expiresAt <= now) {
      return null;
    }
    return { accessToken: candidate.accessToken, expiresAt: candidate.expiresAt };
  } catch {
    return null;
  }
}

export function serializeOidcState(value: OidcState): string {
  return JSON.stringify(value);
}

export function parseOidcState(raw: string | undefined | null): OidcState | null {
  if (!raw) {
    return null;
  }
  try {
    const parsed: unknown = JSON.parse(raw);
    if (typeof parsed !== "object" || parsed === null) {
      return null;
    }
    const candidate = parsed as Partial<OidcState>;
    if (typeof candidate.state !== "string" || typeof candidate.codeVerifier !== "string") {
      return null;
    }
    return {
      state: candidate.state,
      codeVerifier: candidate.codeVerifier,
      returnTo: typeof candidate.returnTo === "string" && candidate.returnTo.startsWith("/") ? candidate.returnTo : "/"
    };
  } catch {
    return null;
  }
}

/** `expiresAt` que se guarda en la cookie: el minimo entre el `expires_in` del IdP y el tope de sesion. */
export function computeExpiresAt(expiresInSeconds: number, now: number = Date.now()): number {
  const capped = Math.max(0, Math.min(expiresInSeconds, SESSION_MAX_SECONDS));
  return now + capped * 1000;
}
