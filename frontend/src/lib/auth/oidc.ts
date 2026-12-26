/**
 * Cliente OIDC minimo (11 §3): descubrimiento, URL de autorizacion y canje del codigo.
 * Solo Authorization Code + PKCE (S256); sin implicit ni client secret (cliente publico).
 */

import { z } from "zod";

const discoverySchema = z.object({
  issuer: z.string(),
  authorization_endpoint: z.string(),
  token_endpoint: z.string(),
  end_session_endpoint: z.string().optional()
});

export type OidcConfiguration = {
  issuer: string;
  authorizationEndpoint: string;
  tokenEndpoint: string;
  endSessionEndpoint?: string;
};

const tokenResponseSchema = z.object({
  access_token: z.string().min(10),
  token_type: z.string().optional(),
  expires_in: z.number().int().positive().optional()
});

export type OidcTokenResponse = {
  accessToken: string;
  expiresInSeconds: number;
};

const DEFAULT_TTL_SECONDS = 900;

export type Fetcher = (input: string, init?: RequestInit) => Promise<Response>;

export async function discoverConfiguration(issuer: string, fetcher: Fetcher = fetch): Promise<OidcConfiguration> {
  const url = `${issuer.replace(/\/+$/u, "")}/.well-known/openid-configuration`;
  const response = await fetcher(url, { headers: { accept: "application/json" }, cache: "no-store" });
  if (!response.ok) {
    throw new Error(`OIDC discovery respondio ${response.status}`);
  }
  const parsed = discoverySchema.parse(await response.json());
  return {
    issuer: parsed.issuer,
    authorizationEndpoint: parsed.authorization_endpoint,
    tokenEndpoint: parsed.token_endpoint,
    endSessionEndpoint: parsed.end_session_endpoint
  };
}

export type AuthorizationUrlInput = {
  clientId: string;
  redirectUri: string;
  state: string;
  codeChallenge: string;
  scope?: string;
};

export function buildAuthorizationUrl(configuration: OidcConfiguration, input: AuthorizationUrlInput): string {
  const url = new URL(configuration.authorizationEndpoint);
  url.searchParams.set("response_type", "code");
  url.searchParams.set("client_id", input.clientId);
  url.searchParams.set("redirect_uri", input.redirectUri);
  url.searchParams.set("scope", input.scope ?? "openid profile email");
  url.searchParams.set("state", input.state);
  url.searchParams.set("code_challenge", input.codeChallenge);
  url.searchParams.set("code_challenge_method", "S256");
  return url.toString();
}

export type ExchangeCodeInput = {
  code: string;
  redirectUri: string;
  clientId: string;
  codeVerifier: string;
};

export async function exchangeCode(
  configuration: OidcConfiguration,
  input: ExchangeCodeInput,
  fetcher: Fetcher = fetch
): Promise<OidcTokenResponse> {
  const body = new URLSearchParams({
    grant_type: "authorization_code",
    code: input.code,
    redirect_uri: input.redirectUri,
    client_id: input.clientId,
    code_verifier: input.codeVerifier
  });
  const response = await fetcher(configuration.tokenEndpoint, {
    method: "POST",
    headers: { "content-type": "application/x-www-form-urlencoded", accept: "application/json" },
    body: body.toString(),
    cache: "no-store"
  });
  if (!response.ok) {
    throw new Error(`El canje del codigo OIDC respondio ${response.status}`);
  }
  const parsed = tokenResponseSchema.parse(await response.json());
  return {
    accessToken: parsed.access_token,
    expiresInSeconds: parsed.expires_in ?? DEFAULT_TTL_SECONDS
  };
}
