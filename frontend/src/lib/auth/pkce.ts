/**
 * OIDC Authorization Code + PKCE (RFC 7636, S256) en WebCrypto, sin dependencias (11 §3).
 * El `code_verifier` y el `state` se generan con `crypto.getRandomValues`; el desafío es
 * BASE64URL(SHA-256(verifier)). La cookie httpOnly de estado guarda ambos y se borra al volver.
 */

const VERIFIER_BYTES = 32; // 32 bytes -> 43 caracteres base64url (minimo RFC 7636)
const STATE_BYTES = 16;

export function base64UrlEncode(bytes: Uint8Array): string {
  let binary = "";
  for (const byte of bytes) {
    binary += String.fromCharCode(byte);
  }
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/u, "");
}

function randomBytes(length: number): Uint8Array {
  const bytes = new Uint8Array(length);
  crypto.getRandomValues(bytes);
  return bytes;
}

/** `code_verifier`: 43 caracteres base64url de 32 bytes aleatorios. */
export function createCodeVerifier(random: (length: number) => Uint8Array = randomBytes): string {
  return base64UrlEncode(random(VERIFIER_BYTES));
}

export function createState(random: (length: number) => Uint8Array = randomBytes): string {
  return base64UrlEncode(random(STATE_BYTES));
}

/** `code_challenge` = BASE64URL(SHA-256(ASCII(code_verifier))). */
export async function codeChallengeS256(verifier: string): Promise<string> {
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(verifier));
  return base64UrlEncode(new Uint8Array(digest));
}

/** Valida el formato del verifier segun RFC 7636 §4.1 (43..128 caracteres unreserved). */
export function isValidCodeVerifier(verifier: string): boolean {
  return /^[A-Za-z0-9\-._~]{43,128}$/u.test(verifier);
}
