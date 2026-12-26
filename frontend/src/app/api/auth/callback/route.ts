import { NextResponse, type NextRequest } from "next/server";
import { discoverConfiguration, exchangeCode } from "@/lib/auth/oidc";
import {
  OIDC_STATE_COOKIE,
  SESSION_COOKIE,
  SESSION_MAX_SECONDS,
  computeExpiresAt,
  cookieOptions,
  parseOidcState,
  serializeSession
} from "@/lib/auth/session";
import { oidcSettings } from "@/lib/config";

export const dynamic = "force-dynamic";

/** Retorno del IdP: valida `state`, canjea el codigo con el verifier y deja la cookie de sesion. */
export async function GET(request: NextRequest) {
  const url = new URL(request.url);
  const code = url.searchParams.get("code");
  const state = url.searchParams.get("state");
  const saved = parseOidcState(request.cookies.get(OIDC_STATE_COOKIE)?.value);
  if (!code || !state || !saved || saved.state !== state) {
    return NextResponse.redirect(new URL("/login?error=state", request.url));
  }
  try {
    const settings = oidcSettings();
    const configuration = await discoverConfiguration(settings.issuer);
    const token = await exchangeCode(configuration, {
      code,
      redirectUri: settings.redirectUri,
      clientId: settings.clientId,
      codeVerifier: saved.codeVerifier
    });
    const response = NextResponse.redirect(new URL(saved.returnTo, request.url));
    response.cookies.set(
      SESSION_COOKIE,
      serializeSession({ accessToken: token.accessToken, expiresAt: computeExpiresAt(token.expiresInSeconds) }),
      cookieOptions(SESSION_MAX_SECONDS)
    );
    response.cookies.set(OIDC_STATE_COOKIE, "", cookieOptions(0));
    return response;
  } catch {
    return NextResponse.redirect(new URL("/login?error=token", request.url));
  }
}
