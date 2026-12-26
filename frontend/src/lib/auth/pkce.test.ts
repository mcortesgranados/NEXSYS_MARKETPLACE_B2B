import { describe, expect, it } from "vitest";
import { base64UrlEncode, codeChallengeS256, createCodeVerifier, createState, isValidCodeVerifier } from "@/lib/auth/pkce";

describe("PKCE S256 (RFC 7636)", () => {
  it("calcula el challenge del vector de ejemplo del RFC 7636 apendice B", async () => {
    const verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk";
    await expect(codeChallengeS256(verifier)).resolves.toBe("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM");
  });

  it("genera un code_verifier de 43 caracteres base64url valido para RFC 7636", () => {
    const verifier = createCodeVerifier();
    expect(verifier).toHaveLength(43);
    expect(isValidCodeVerifier(verifier)).toBe(true);
    expect(verifier).toMatch(/^[A-Za-z0-9\-._~]{43,128}$/u);
    expect(createCodeVerifier()).not.toBe(verifier);
  });

  it("rechaza verifiers demasiado cortos o con caracteres fuera del alfabeto", () => {
    expect(isValidCodeVerifier("corto")).toBe(false);
    expect(isValidCodeVerifier("a".repeat(43) + "+")).toBe(false);
    expect(isValidCodeVerifier("a".repeat(43))).toBe(true);
  });

  it("generate un state aleatorio en base64url y sin relleno", () => {
    const state = createState();
    expect(state).toMatch(/^[A-Za-z0-9_-]+$/u);
    expect(createState()).not.toBe(state);
  });

  it("codifica en base64url sin + / ni =", () => {
    expect(base64UrlEncode(new Uint8Array([251, 255, 191]))).toBe("-_-_");
    expect(base64UrlEncode(new TextEncoder().encode("hola"))).toBe("aG9sYQ");
  });
});
