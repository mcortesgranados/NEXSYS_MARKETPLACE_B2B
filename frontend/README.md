# Portal del reseller — Marketplace Nexsys

Base del portal (paquete **FE-01**, 4 sesiones): Next.js (App Router) + TypeScript + Tailwind, i18n es/en, sesión OIDC Authorization Code + PKCE con cookie `httpOnly`, BFF-lite, `GET /api/v1/me`, navegación por rol, manejo de `ProblemDetail` y CI con `lint`, `typecheck`, `test` y `build`.

La especificación está en [`docs/11_frontend_portal.md`](../docs/11_frontend_portal.md) y el estado en [`PROGRESO.md`](../PROGRESO.md).

## Cómo correrlo en local

```powershell
# 1) Backend en perfil local (puerto 8080) con PostgreSQL de pruebas
#    (ver AI_CONTEXT.md §3 "Cómo correr PostgreSQL sin Docker en esta máquina")
cd ..\marketplace-core
$env:SPRING_PROFILES_ACTIVE = "local"; mvn spring-boot:run

# 2) Portal (puerto 3000)
cd ..\frontend
Copy-Item .env.example .env.local   # completar NEXSYS_DEMO_* si se usa el acceso local
npm install
npm run dev
```

Con `NEXSYS_AUTH_MODE=local` la pantalla `/login` pide `tenantId`, `subject` y `roles` y el Route Handler `/api/auth/local` canjea un token del emisor de pruebas del backend (`POST /api/v1/auth/local-token`, WF-12). En producción (`NEXSYS_AUTH_MODE=oidc`) `/login` redirige al IdP con `state` + `code_challenge` (S256) y el callback valida `state`, canjea el código con el `code_verifier` y deja la cookie `nexsys_session` (`httpOnly`, `SameSite=Lax`, `Secure` en producción). El navegador nunca ve el JWT.

## Comandos

| Comando | Qué hace |
|---|---|
| `npm run dev` / `npm start` | Servidor de desarrollo / de producción en el puerto 3000 |
| `npm run lint` | ESLint (flat config con `eslint-config-next`); `localStorage` está prohibido por regla |
| `npm run typecheck` | `tsc --noEmit` con `strict` y `noUncheckedIndexedAccess` |
| `npm run test` | Vitest (lógica en node, componentes con Testing Library + jsdom, API simulada con MSW) |
| `npm run api:types` | Regenera `src/lib/api/schema.d.ts` desde `../docs/api/openapi.json` |
| `npm run api:check` | Regenera los tipos y falla si el contrato cambió sin regenerar (se usa en CI) |
| `npm run build` | Build de producción de Next.js |

## Mapa

```
src/
  app/
    layout.tsx · page.tsx (inicio) · login/ · error.tsx · not-found.tsx
    catalog/ quotes/ orders/ invoices/ admin/     -> placeholders de FE-02…FE-06
    api/auth/{login,callback,local,logout}/route.ts   -> OIDC PKCE, acceso local de demo, cierre
    api/bff/[...path]/route.ts                         -> BFF-lite (reenvía con el Bearer de la cookie)
  components/  PortalHeader · ProblemAlert · LocalLoginForm · SectionPlaceholder · QueryProvider
  lib/
    auth/{pkce,session,oidc}.ts      -> PKCE S256, cookie httpOnly, cliente OIDC mínimo
    api/{client,server,me,types}.ts  -> BFF-lite, llamada servidor, /me y alias del contrato
    problem.ts · i18n.ts · nav.ts · config.ts · locale.ts
```

## Límites declarados de FE-01

- Las secciones `/catalog`, `/quotes`, `/orders`, `/invoices` y `/admin` son placeholders: llegan en FE-02…FE-06 (dependen de E3, E5, E7, E8, E9).
- `NEXSYS_AUTH_MODE=oidc` está implementado pero no se ha probado contra un IdP real (no hay uno en local); el flujo PKCE se prueba con vectores RFC 7636 y un `fetcher` simulado.
- La prueba E2E con Playwright y axe es FE-07; el `build` y los tests unitarios/componente sí corren en CI.
- `TanStack Query` y `Zod` están instalados y se usan (proveedor y validación del acceso local); `React Hook Form` llega con los formularios de FE-04.
- npm 11 tiene un bug de arborist al resolver los peers de `eslint-config-next`; `.npmrc` fija `legacy-peer-deps=true` para que `npm ci` funcione en CI.
