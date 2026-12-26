import { NextResponse, type NextRequest } from "next/server";
import { OIDC_STATE_COOKIE, SESSION_COOKIE, cookieOptions } from "@/lib/auth/session";

export const dynamic = "force-dynamic";

/** Cierra la sesion del portal: borra la cookie httpOnly y vuelve a /login. */
export async function POST(request: NextRequest) {
  const response = NextResponse.redirect(new URL("/login", request.url), { status: 303 });
  response.cookies.set(SESSION_COOKIE, "", cookieOptions(0));
  response.cookies.set(OIDC_STATE_COOKIE, "", cookieOptions(0));
  return response;
}
