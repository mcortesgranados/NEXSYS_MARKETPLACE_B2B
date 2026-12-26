import { describe, expect, it } from "vitest";
import { buildAuthorizationUrl, discoverConfiguration, exchangeCode, type Fetcher, type OidcConfiguration } from "@/lib/auth/oidc";

const configuration: OidcConfiguration = {
  issuer: "https://idp.example",
  authorizationEndpoint: "https://idp.example/authorize",
  tokenEndpoint: "https://idp.example/token"
};

function jsonResponse(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });
}

describe("OIDC Authorization Code + PKCE", () => {
  it("construye la URL de autorizacion con S256, state y redirect_uri", () => {
    const url = new URL(
      buildAuthorizationUrl(configuration, {
        clientId: "nexsys-portal",
        redirectUri: "http://localhost:3000/api/auth/callback",
        state: "s1",
        codeChallenge: "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"
      })
    );
    expect(url.origin + url.pathname).toBe("https://idp.example/authorize");
    expect(url.searchParams.get("response_type")).toBe("code");
    expect(url.searchParams.get("code_challenge_method")).toBe("S256");
    expect(url.searchParams.get("code_challenge")).toBe("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM");
    expect(url.searchParams.get("state")).toBe("s1");
    expect(url.searchParams.get("scope")).toBe("openid profile email");
    expect(url.searchParams.get("redirect_uri")).toBe("http://localhost:3000/api/auth/callback");
  });

  it("descubre los endpoints desde /.well-known/openid-configuration", async () => {
    const fetcher: Fetcher = async () =>
      jsonResponse({
        issuer: "https://idp.example",
        authorization_endpoint: "https://idp.example/authorize",
        token_endpoint: "https://idp.example/token",
        end_session_endpoint: "https://idp.example/logout"
      });
    const discovered = await discoverConfiguration("https://idp.example/", fetcher);
    expect(discovered).toEqual({ ...configuration, endSessionEndpoint: "https://idp.example/logout" });
  });

  it("canjea el codigo enviando el code_verifier y lee el access_token", async () => {
    let sentBody = "";
    const fetcher: Fetcher = async (_input, init) => {
      sentBody = String(init?.body ?? "");
      return jsonResponse({ access_token: "eyJhbGciOiJIUzI1NiJ9.token", token_type: "Bearer", expires_in: 900 });
    };
    const token = await exchangeCode(
      configuration,
      { code: "abc", redirectUri: "http://localhost:3000/api/auth/callback", clientId: "nexsys-portal", codeVerifier: "v".repeat(43) },
      fetcher
    );
    expect(token).toEqual({ accessToken: "eyJhbGciOiJIUzI1NiJ9.token", expiresInSeconds: 900 });
    const params = new URLSearchParams(sentBody);
    expect(params.get("grant_type")).toBe("authorization_code");
    expect(params.get("code")).toBe("abc");
    expect(params.get("code_verifier")).toBe("v".repeat(43));
    expect(params.get("client_id")).toBe("nexsys-portal");
  });

  it("falla si el IdP responde con error", async () => {
    const fetcher: Fetcher = async () => jsonResponse({ error: "invalid_grant" }, 400);
    await expect(
      exchangeCode(configuration, { code: "abc", redirectUri: "http://localhost:3000/cb", clientId: "c", codeVerifier: "v".repeat(43) }, fetcher)
    ).rejects.toThrow(/400/u);
  });
});
