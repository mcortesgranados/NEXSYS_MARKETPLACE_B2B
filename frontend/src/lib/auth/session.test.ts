import { describe, expect, it } from "vitest";
import {
  OIDC_STATE_TTL_SECONDS,
  SESSION_MAX_SECONDS,
  computeExpiresAt,
  cookieOptions,
  parseOidcState,
  parseSession,
  serializeOidcState,
  serializeSession
} from "@/lib/auth/session";

describe("sesion en cookie httpOnly (11 §3)", () => {
  it("serializa y relee la sesion vigente", () => {
    const raw = serializeSession({ accessToken: "eyJhbGciOiJIUzI1NiJ9.token", expiresAt: 2_000 });
    expect(parseSession(raw, 1_000)).toEqual({ accessToken: "eyJhbGciOiJIUzI1NiJ9.token", expiresAt: 2_000 });
  });

  it("rechaza sesiones vencidas, vacias o corruptas", () => {
    expect(parseSession(serializeSession({ accessToken: "eyJhbGciOiJIUzI1NiJ9.token", expiresAt: 1_000 }), 1_000)).toBeNull();
    expect(parseSession(undefined)).toBeNull();
    expect(parseSession("no-es-json")).toBeNull();
    expect(parseSession(JSON.stringify({ accessToken: "corto", expiresAt: 9_999 }))).toBeNull();
    expect(parseSession(JSON.stringify({ accessToken: "eyJhbGciOiJIUzI1NiJ9.token" }))).toBeNull();
  });

  it("la cookie es httpOnly, SameSite=Lax, path / y Secure solo en produccion", () => {
    const options = cookieOptions(60);
    expect(options.httpOnly).toBe(true);
    expect(options.sameSite).toBe("lax");
    expect(options.path).toBe("/");
    expect(options.maxAge).toBe(60);
    expect(options.secure).toBe(process.env.NODE_ENV === "production");
  });

  it("el vencimiento se limita al tope de 8 horas y al expires_in del IdP", () => {
    expect(computeExpiresAt(900, 0)).toBe(900_000);
    expect(computeExpiresAt(24 * 3600, 0)).toBe(SESSION_MAX_SECONDS * 1000);
    expect(computeExpiresAt(-5, 0)).toBe(0);
  });

  it("el estado OIDC exige state y verifier, y solo acepta returnTo interno", () => {
    const raw = serializeOidcState({ state: "s1", codeVerifier: "v".repeat(43), returnTo: "/orders" });
    expect(parseOidcState(raw)).toEqual({ state: "s1", codeVerifier: "v".repeat(43), returnTo: "/orders" });
    expect(parseOidcState(serializeOidcState({ state: "s1", codeVerifier: "v", returnTo: "https://evil.example" }))?.returnTo).toBe("/");
    expect(parseOidcState(undefined)).toBeNull();
    expect(parseOidcState(JSON.stringify({ state: "s1" }))).toBeNull();
    expect(OIDC_STATE_TTL_SECONDS).toBe(600);
  });
});
