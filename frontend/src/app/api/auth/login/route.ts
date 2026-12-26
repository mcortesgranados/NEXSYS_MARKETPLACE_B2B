import { NextResponse, type NextRequest } from "next/server";
import { buildAuthorizationUrl, discoverConfiguration } from "@/lib/auth/oidc";
import { codeChallengeS256, createCodeVerifier, createState } from "@/lib/auth/pkce";
import {
  OIDC_STATE_COOKIE,
  OIDC_STATE_TTL_SECONDS,
  cookieOptions,
  serializeOidcState
} from "@/lib/auth/session";
import { authMode, oidcSettings } from "@/lib/config";

export const dynamic = "force-dynamic";

/** Inicio del flujo OIDC Authorization Code + PKCE (11 §3). */
export async function GET(request: NextRequest) {
  if (authMode() === "local") {
    return NextResponse.redirect(new URL("/login", request.url));
  }
  const settings = oidcSettings();
  if (!settings.issuer) {
    return NextResponse.redirect(new URL("/login?error=config", request.url));
  }
  try {
    const configuration = await discoverConfiguration(settings.issuer);
    const state = createState();
    const codeVerifier = createCodeVerifier();
    const codeChallenge = await codeChallengeS256(codeVerifier);
    const target = buildAuthorizationUrl(configuration, {
      clientId: settings.clientId,
      redirectUri: settings.redirectUri,
      state,
      codeChallenge,
      scope: settings.scope
    });
    const response = NextResponse.redirect(target);
    response.cookies.set(
      OIDC_STATE_COOKIE,
      serializeOidcState({ state, codeVerifier, returnTo: "/" }),
      cookieOptions(OIDC_STATE_TTL_SECONDS)
    );
    return response;
  } catch {
    return NextResponse.redirect(new URL("/login?error=idp", request.url));
  }
}
