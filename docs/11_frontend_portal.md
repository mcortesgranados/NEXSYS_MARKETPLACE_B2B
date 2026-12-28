# Frontend — Portal del reseller

## 8 paquetes, 32 sesiones y un gate (G9) para que el marketplace se use desde una interfaz, no solo desde Swagger

> **Alcance.** Primer corte del frontend: el portal del reseller. Entra login, catálogo y búsqueda, precio explicable, carrito, cotización con versiones y aprobación de descuento, orden y factura. Queda fuera de este corte la consola de operaciones interna, el chat del copiloto, suscripciones y logística en UI, y la app móvil. Este documento aterriza el contenedor «Portal web (SPA React / Next.js)» de `03` §3.2 y el ADR-09 (API-first), que hasta ahora estaban en la arquitectura pero no en el plan de `06`.

> **Regla de honestidad.** **FE-01 a FE-07 están cerrados (26–28 dic):** el portal tiene login OIDC PKCE con cookie `httpOnly`, catálogo y ficha de SKU, carrito, cotizaciones con versiones, órdenes y facturas, y una suite E2E con Playwright y axe contra un backend simulado del contrato (`e2e/stub-backend.mjs`); **77 pruebas Vitest** y **16 E2E** verdes, `lint`, `typecheck` y `build` en verde (17 rutas). Queda FE-08 (operación del portal); `/admin` sigue como placeholder y la suite E2E no corre contra el `marketplace-core` real en esta máquina (el job de CI la levanta con el stub; contra el backend real en compose queda para FE-08).

---

## 1. Por qué faltaba y qué se corrige

El plan original de `06` era solo backend: 51 paquetes (WF-01…WF-51), 160 sesiones y 9 gates (G0…G8), todos Spring Boot o FastAPI. `03` §3.2 dibujaba el portal web como contenedor y `06` §3.7 dejaba «App móvil / portal de autoservicio» fuera del camino. Un marketplace que solo se usa por API no es el producto que Nexsys necesita: el comprador del reseller, el aprobador y el vendedor trabajan en pantalla.

Con la decisión tomada (misma persona, primer corte = portal del reseller):

| Antes | Ahora |
|---|---|
| 51 paquetes, 160 sesiones, 9 gates | **59 paquetes** (51 backend + 8 frontend), **192 sesiones** (160 + 32), **10 gates** (G0–G8 + **G9**) |
| Frontend solo como contenedor en el diagrama | Track FE con paquetes, sesiones, gate y pruebas E2E |
| Sin fecha para el portal | FE-01 tras E4; FE-02 tras E5; FE-03/04 tras E7; FE-05 tras E8; FE-06 tras E9; FE-07/08 al final |

---

## 2. Usuarios y roles del portal

Del modelo de negocio (`01` §3): el **comprador** es la cuenta del reseller; el **usuario** es la persona que inicia sesión y puede tener rol de comprador, aprobador, vendedor, administrador o consulta (ver `01` §3 «comprador, usuario y cliente final»). La UI **oculta o deshabilita** lo que el rol no puede hacer, pero la autorización real la impone el backend (E4, `03` §6). Un `403` del API se muestra tal cual, con su `code` y su `correlationId`.

| Rol | Qué hace en el portal (primer corte) |
|---|---|
| Comprador | Cataloga, cotiza, convierte a orden, consulta facturas |
| Aprobador | Revisa y aprueba o rechaza solicitudes de descuento de una versión concreta; no puede aprobar la propia |
| Vendedor | Prepara cotizaciones para sus cuentas |
| Administrador | Gestiona usuarios del propio tenant (solo lectura en este corte) |
| Consulta | Solo lectura de catálogo, cotizaciones y facturas |

---

## 3. Stack y arquitectura

Decisión alineada con `03` §3.2 («SPA React / Next.js») y ADR-09 (API-first, `ProblemDetail`, `ETag`, `Idempotency-Key`):

| Pieza | Elección | Por qué |
|---|---|---|
| Framework | **Next.js (App Router) + React + TypeScript** | Es lo que ya declara `03` §3.2; SSR útil para catálogo; un solo repo y un solo despliegue |
| Estilos | Tailwind CSS + componentes tipo shadcn/ui | Sin librería pesada; accesibilidad por defecto; tokens de diseño propios |
| Estado de servidor | TanStack Query | Caché, reintentos y invalidación explícita; nada de precios en estado cliente |
| Formularios | React Hook Form + Zod | Validación de formato en el borde; las reglas de negocio las valida el API |
| Cliente API | Tipos generados desde `docs/api/openapi.json` (`openapi-typescript`) | El contrato manda: si cambia el OpenAPI, falla el typecheck |
| Sesión | OIDC **Authorization Code + PKCE** contra el IdP; tokens en cookie `httpOnly`/`Secure`/`SameSite=Lax` gestionada por Route Handlers de Next.js | Nada de tokens en `localStorage`; el navegador no ve el JWT |
| Llamadas al API | **BFF-lite** en Next.js: los Route Handlers reenvían el token del usuario a `/api/v1` y no usan identidad de servicio | Evita CORS, oculta el token y mantiene el `tenant_id` derivado del usuario; cero lógica de negocio |
| Errores | Interceptor que lee `ProblemDetail` (`code`, `detail`, `correlationId`) y lo mapea por `code`, nunca por el texto | Los mensajes se pueden traducir sin romperse |
| Idempotencia | `Idempotency-Key` generada una vez por intención de envío de orden y reutilizada en los reintentos | Un doble clic no crea dos órdenes |
| Concurrencia | `ETag` de la versión de cotización + `If-Match` en `PATCH`/`PUT`; `412` muestra conflicto, no «último gana» | Regla de `05` §2.2; WF-23/WF-26 ya la exigen |
| Observabilidad | `correlationId` que devuelve el API se muestra en el detalle del error; web-vitals de las rutas clave | Un usuario puede reportar «el error ABC» y se encuentra en logs |

**Lo que el portal nunca hace:** calcular precios, impuestos ni totales; decidir permisos; firmar ni aprobar en nombre de otro; llamar al API con una credencial de servicio; persistir el borrador del copiloto (fuera del corte).

---

## 4. Mapa de pantallas

| Ruta | Pantalla | Qué muestra / hace | API que usa | Paquete |
|---|---|---|---|---|
| `/login` | Inicio de sesión | Redirección OIDC por PKCE; retorno con cookie de sesión | IdP + `GET /api/v1/me` | FE-01 |
| `/` | Inicio | Accesos a catálogo, cotizaciones, órdenes y facturas según rol | `GET /me` | FE-01 |
| `/catalog` | Catálogo | Búsqueda por texto y atributos, categoría, fabricante; solo SKUs autorizados para el partner; paginación | `GET /catalog/search`, `GET /manufacturers` (authorized) | FE-02 |
| `/catalog/[skuId]` | Ficha de SKU | Descripción, atributos, precio con desglose, disponibilidad con `observedAt` y lead time, documentos | `POST /pricing/calculations`, `GET /inventory/availability` | FE-02 |
| `/cart` | Carrito | Líneas, cantidades, recálculo, expiración; avisa si un precio venció | `/cart*` | FE-03 |
| `/quotes` · `/quotes/[id]` | Cotizaciones | Listado y detalle con versiones; estados; enviar, aceptar, rechazar, cancelar con `If-Match` | `/quotes*` | FE-04 |
| `/quotes/[id]/discount` | Descuento | Solicitud; vista del aprobador con aprobar/rechazar; oculto para quien no aprueba | `/discount-requests*` | FE-04 |
| `/orders` · `/orders/[id]` | Órdenes | Crear desde versión aceptada con `Idempotency-Key`; confirmar; cancelar; línea de tiempo de estados | `/orders*` | FE-05 |
| `/invoices` · `/invoices/[id]` | Facturas | Estado, líneas, impuestos, totales, notas crédito | `/invoices*` | FE-06 |
| `*` (transversal) | Errores y permisos | `ProblemDetail` con `code` + `correlationId`; 403/404/409/412/422 con acción siguiente | — | FE-01, FE-07 |

Fuera de este corte: `/admin` (consola de operaciones), `/copilot`, `/subscriptions`, `/shipments`.

---

## 5. Reglas de UX y de dominio en pantalla

1. **El precio se muestra, no se calcula.** Todo importe viene del API (`priceCalculationId`, `breakdown` de 7 pasos, moneda, `validUntil`). El portal solo formatea; si el desglose no viene, no se inventa.
2. **La vigencia es visible.** La ficha y el carrito muestran `validUntil`; si vence, el portal llama a recalcular y avisa antes de que el usuario falle al confirmar (`PRICE_EXPIRED`).
3. **La idempotencia se vive, no se explica.** El botón «Crear orden» genera la clave al iniciar la intención y la mantiene durante los reintentos; un doble clic devuelve la misma orden, no dos.
4. **Los conflictos no se esconden.** `409`, `412`, `422` abren un diálogo con la acción siguiente: recargar la versión, resolver el descuento pendiente, corregir la cantidad, reintentar.
5. **Los permisos se muestran, no se otorgan.** La UI deshabilita lo que el rol no puede; el servidor decide siempre. Un `403` no se convierte en «algo salió mal».
6. **Los estados vacíos enseñan.** Sin SKU autorizados, sin cotizaciones, sin facturas: mensaje claro y siguiente paso, no una tabla en blanco.
7. **Accesibilidad AA.** Foco visible, navegación por teclado en los flujos críticos, etiquetas en formularios, contraste, mensajes de error asociados al campo; se verifica con axe en CI.
8. **Idioma y moneda.** Español e inglés en la interfaz; moneda y formato regional salen del contrato/moneda de la orden, no de la configuración del navegador.
9. **Sin jerga interna.** El usuario ve «precio vigente hasta» y «stock disponible al…», no `PriceCalculation` ni `availability_promise`.

---

## 6. Paquetes de frontend

Cada paquete FE son **4 sesiones** (2 semanas de una persona al 25 % o una semana de dedicación). Suma **32 sesiones**. Todos pasan el DoD de `06` §3.2 adaptado: `npm run lint`, `typecheck`, `test`, `build` verdes; E2E del flujo tocado; sin tokens en `localStorage`; sin cálculo de precios en cliente.

| Paquete | Entrega | Depende de | S |
|---|---|---|---|
| **FE-01** | Base del portal: Next.js + TS + Tailwind, layout, i18n es/en, OIDC PKCE, BFF-lite con cookie `httpOnly`, `GET /me`, navegación por rol, manejo de `ProblemDetail`, CI (`lint`, `typecheck`, `test`, `build`) | E4 (WF-12…14) | 4 |
| **FE-02** | Catálogo y ficha de SKU: búsqueda, filtros, paginación, precio con desglose, disponibilidad con `observedAt`, estados vacío/carga/error | E3, E5 (WF-10, WF-11, WF-15, WF-16) | 4 | **Hecho (27-dic)** |
| **FE-03** | Precio explicable y carrito: desglose de 7 pasos, vigencia, moneda, líneas, recálculo, expiración y `PRICE_EXPIRED` | E7 (WF-22) | 4 | **Hecho (28-dic)** |
| **FE-04** | Cotizaciones versionadas y descuentos: listado, detalle, versiones, enviar/aceptar/rechazar/cancelar con `If-Match`, solicitud y aprobación de descuento, bloqueo de auto-aprobación | E7 (WF-23, WF-24), E5 (WF-17), E4 (WF-13) | 4 | **Hecho (28-dic)** |
| **FE-05** | Orden: crear desde versión aceptada con `Idempotency-Key`, confirmar, cancelar, línea de tiempo de estados, diálogos de `409`/`412`/`422` | E8 (WF-25…WF-29) | 4 | **Hecho (28-dic)** |
| **FE-06** | Facturación: lista y detalle de factura, estado, líneas, impuestos, totales, notas crédito | E9 (WF-31…WF-33) | 4 | **Hecho (28-dic)** |
| **FE-07** | E2E, accesibilidad y contrato: Playwright de los flujos felices y de error, axe en rutas clave, contract tests contra OpenAPI/MWS, matriz rol × acción | FE-01…FE-06 | 4 | **Hecho (28-dic)** |
| **FE-08** | Operación del portal: contenedor Next.js en compose, variables y secretos, web-vitals y `correlationId`, `error.tsx`, runbook de sesión expirada y guía de demo | FE-07, E14 | 4 |

**Gate G9 (cierra el portal del reseller):** E2E en verde del flujo login → catálogo → precio → carrito → cotización → aprobación de descuento → orden → factura; axe sin violaciones críticas en las rutas del flujo; 0 llamadas de escritura desde el navegador con token en `localStorage`; doble clic en «Crear orden» devuelve una sola orden; `403`, `409`, `412` y `422` muestran su `code` y su `correlationId`.

> **FE-01 cerrado (26-dic, 33/192 S = 17,2 %; 11/59 paquetes = 18,6 %; track FE 1/8).** Carpeta `frontend/`: Next.js 16.5.3 + React 19 + TypeScript 5.9 + Tailwind 4, `src/app` con `/login`, `/` y placeholders por sección; `src/app/api/auth/{login,callback,local,logout}` (PKCE S256 con `state` y `code_verifier` en cookie httpOnly de 10 min; `/api/auth/local` canjea el emisor de pruebas del backend cuando `NEXSYS_AUTH_MODE=local`); `src/app/api/bff/[...path]` que reenvía el Bearer de la cookie y las cabeceras del contrato (`Idempotency-Key`, `If-Match`, `X-Correlation-Id`, `ETag`, `Idempotency-Replayed`, `Retry-After`); `src/lib/auth/{pkce,session,oidc}`, `src/lib/api/{client,server,me,types}` con tipos generados de `docs/api/openapi.json` (`openapi-typescript`, `npm run api:check` falla si divergen), `src/lib/problem.ts` (ProblemDetail → `ProblemError`), `src/lib/i18n.ts` (es/en, traducción de errores por `code`), `src/lib/nav.ts` (matriz rol → secciones: ADMIN 5; SALES, SALES_MANAGER y RESELLER 4; FINANCE 3; VIEWER 3; PLATFORM_ADMIN 1; un permiso de `/me` habilita la sección). Componentes `PortalHeader`, `ProblemAlert` (`role="alert"` con `code` y `correlationId`), `LocalLoginForm`, `SectionPlaceholder`, `QueryProvider`. Pruebas: 34 Vitest (PKCE con el vector RFC 7636, sesión y cookie, OIDC con `fetcher` simulado, ProblemDetail e i18n, navegación por rol, `fetchApi` con MSW, `ProblemAlert` con Testing Library + jsdom). Lint con `localStorage` prohibido por regla; CSP y cabeceras de seguridad en `next.config.ts`. `.npmrc` con `legacy-peer-deps=true` (npm 11 falla resolviendo los peers de `eslint-config-next`). Límites: `NEXSYS_AUTH_MODE=oidc` no se probó contra un IdP real; Playwright y axe son FE-07; `React Hook Form` llega con FE-04; los placeholders no consultan el API.

> **FE-02 cerrado (27-dic) — track FE 2 de 8 (8 de 32 S = 25,0 %); global 73/192 S = 38,0 %, 23/59 paquetes = 39,0 %.** Pantallas `/catalog` y `/catalog/[skuId]` con `CatalogSearch` (texto + facetas del API como filtros `aria-pressed`, paginación, `eligibleCount`, estados vacío/carga/error con `ProblemAlert`) y `SkuDetail` (precio pedido a `POST /api/v1/pricing/calculations` y mostrado sin recalcular: base, descuento, final, `validUntil`, aviso de aprobación con `approvalId` y desglose de 7 pasos). `lib/catalog/format.ts` formatea con los decimales del importe devuelto y la moneda del contrato; `lib/catalog/search.ts` arma `q`/`attrs`/`page`/`skuId`. Backend: `GET /api/v1/catalog/search` acepta `skuId` opcional (retrocompatible). `schema.d.ts` regenerado (89 operaciones). 17 pruebas Vitest nuevas (51 en total); `lint`/`typecheck`/`test`/`build` verdes. Límites: el partner viaja en la URL (`/me` aún no expone `partnerId`); la disponibilidad con `observedAt` no se muestra porque inventario es E6; Playwright/axe son FE-07; G3 sigue pendiente de E6.

 > **FE-03 + FE-04 cerrados (28-dic) — track FE 4 de 8 (16 de 32 S = 50,0 %); global 97/192 S = 50,5 %, 31/59 paquetes = 52,5 %, gate G4 verde.** Pantallas `/cart` (`CartPanel`: crear carrito con `partnerId` y moneda, agregar y quitar líneas, recalcular con aviso de líneas `repriced`, tabla con unitario, total, vigencia y estado `OK`/`PRICE_EXPIRED`, «Crear cotización» con `POST /api/v1/quotes {cartId}` y salto a `/quotes/{id}`, `ProblemAlert` por `code`), `/quotes` (`QuoteList`: número, estado, versión vigente, total, vigencia, partner y enlace al detalle, paginación, vacío y error) y `/quotes/[id]` (`QuoteDetail`: estado y estado de la versión `ACTIVE`/`SUPERSEDED`, `snapshotHash`, líneas, selector de versiones con `GET /quotes/{id}/versions/{n}`, acciones según estado y rol con `If-Match: "<versionNumber>"` y `{reason}` en rechazar, cancelar y aprobar con motivo, nota de que solo ADMIN o SALES_MANAGER aprueban, historial de transiciones). Backend: `GET /api/v1/quotes?status=&page=&size=` (`QuoteService.list`, `QuoteController.listQuotes`, `QuoteSummaryResponse`, `QuotePageResponse`; 114 operaciones OpenAPI) porque el listado no existía. 7 pruebas Vitest nuevas (58 en total); `lint`/`typecheck`/`test`/`build` verdes (16 rutas). Límites: `If-Match` se envía pero el backend no lo hace cumplir todavía (sin `412`); el listado filtra por estado en memoria; `partnerId` y `skuId` se escriben como UUID; la solicitud y aprobación de descuento dentro de la cotización no están en la UI (la aprobación de la cotización es el comando `approve`/`reject` de WF-24 y el flujo de descuento de WF-17 sigue separado); sin Playwright/axe (FE-07); `tax_total` en 0.
> **FE-05 cerrado (28-dic) — track FE 5 de 8 (20 de 32 S = 62,5 %); global 119/192 S = 62,0 %, 38/59 paquetes = 64,4 %, 9/14 etapas, 5/10 gates; G9 sigue pendiente de FE-06…FE-08.** Pantallas `/orders` (`OrderList`: filtro por estado, paginación, total congelado, fecha y partner, vacío con siguiente paso y `ProblemAlert`) y `/orders/[id]` (`OrderDetail`: estado y crédito, totales, líneas con estado de reserva, línea de tiempo de estados con motivo, actor y fecha; confirmar y cancelar solo para ADMIN/SALES_MANAGER/SALES con `{reason}`; `ProblemAlert` para el resto). `ConflictDialog` + `src/lib/orders/conflict.ts` deciden la acción siguiente por `status` y `code` (recargar en `ILLEGAL_STATE_TRANSITION`, `PRECONDITION_FAILED`, `QUOTE_*`, `NOT_FOUND`; reintentar en `CONCURRENT_MODIFICATION` e `IDEMPOTENCY_IN_PROGRESS`; clave nueva en `IDEMPOTENCY_KEY_REUSED`) y muestran `code` + `correlationId`. En `/quotes/[id]`, una cotización `ACCEPTED` ofrece «Crear orden»: genera la `Idempotency-Key` al iniciar la intención, la reutiliza en los reintentos (un doble clic o un reintento tras error devuelven la misma orden), llama a `POST /quotes/{id}/versions/{n}/convert` y navega a `/orders/{id}`. Backend: `GET /api/v1/orders?status=&page=&size=` (`OrderService.list`, `OrderSummaryResponse`, `OrderPageResponse`; 130 operaciones OpenAPI), porque el listado no existía. 9 pruebas Vitest nuevas (67 en total); `lint`/`typecheck`/`test`/`build` verdes (16 rutas). Límites: los importes de orden viajan como número JSON y se normalizan a texto con `toAmountString` sin calcular nada en cliente; «Asignar» (allocate) y la PO del cliente no se exponen en la UI (fuera del alcance de FE-05); la UI oculta confirmar/cancelar a RESELLER/FINANCE/VIEWER según la matriz de `PermissionCatalog`, pero quien decide es el backend; `If-Match` sigue sin efecto en las órdenes (no hay `412` en su contrato); sin Playwright/axe (FE-07).

> **FE-06 cerrado (28-dic) — track FE 6 de 8 (24 de 32 S = 75,0 %); global 138/192 S = 71,9 %, 43/59 paquetes = 72,9 %, 10/14 etapas, 6/10 gates; G9 sigue pendiente de FE-07 y FE-08.** Pantallas `/invoices` (`InvoiceList`: `GET /invoices?status=`, tabla con número, estado, total, saldo y vencimiento, filtro por estado, vacío con siguiente paso y `ProblemAlert`) y `/invoices/[id]` (`InvoiceDetail`: estado, partner, origen, emisión y vencimiento; totales con subtotal, impuesto, redondeo, total, pagado, acreditado y saldo; líneas con descripción, cantidad, unitario, tasa, impuesto y total; notas crédito; pagos; acciones solo para ADMIN/FINANCE (permiso `invoice:issue`): registrar pago con `POST /invoices/{id}/payments`, `Idempotency-Key` estable entre reintentos y `{paymentReference, amount}`, y emitir nota crédito con `POST /invoices/{id}/credit-notes` y `{reason, amount}`; validación local de importe y referencia/motivo; `ProblemAlert` para el resto). `ConflictDialog` admite textos por recurso (`labels`) y la factura le pasa los suyos; un 409/412/422 abre el diálogo (recargar; reintentar el pago con la misma clave; clave nueva si cambió el cuerpo) y el detalle se recarga tras cada acción exitosa. Claves i18n nuevas (`invoice.nextNewKey`, `invoice.conflictRetry`, `invoice.columnDate` y `problem.OVERPAYMENT`) y `formatDay` para fechas sin hora. 6 pruebas Vitest nuevas (73 en total); `lint`/`typecheck`/`test`/`build` verdes (17 rutas). Límites: el listado no pagina (el API devuelve la lista completa del tenant); RESELLER y VIEWER ven el enlace en la navegación pero el API les responde 403 `FORBIDDEN` porque no tienen `invoice:read` y la página lo muestra como `ProblemAlert`; no se expone la emisión de factura desde la orden (`POST /invoices` es de ADMIN/FINANCE, fuera del alcance de FE-06); no hay formulario de anulación (`VOID`); sin Playwright/axe (FE-07); `If-Match` sigue sin efecto.

> **FE-07 cerrado (28-dic) — track FE 7 de 8 (28 de 32 S = 87,5 %); global 147/192 S = 76,6 %, 46/59 paquetes = 78,0 %, 11/14 etapas, 7/10 gates; G9 queda pendiente de FE-08.** Suite E2E en `frontend/e2e/`: `stub-backend.mjs` (doble del contrato `/api/v1` con máquina de estados de cotización, orden y factura, `ProblemDetail` con `code`/`correlationId` y tres endpoints de control `_e2e`), `support.ts` (login local, API directa y siembra de escenarios), `portal.spec.ts` (flujo feliz paso a paso: login → catálogo → ficha → precio → carrito → cotización → aprobación → envío → aceptación → doble clic en «Crear orden» con una sola orden → confirmar → factura → pago parcial → nota crédito), `errors.spec.ts` (matriz rol × acción: navegación de ADMIN, SALES_MANAGER, SALES, FINANCE, RESELLER, VIEWER y PLATFORM_ADMIN; SALES sin botones de aprobar y 403 en el API; VIEWER con 403 `NOT_AUTHORIZED` y `correlationId` en facturas; 409 `ILLEGAL_STATE_TRANSITION` con diálogo y recarga; 412 `PRECONDITION_FAILED` con `ProblemAlert` y reintento tras recargar; 422 `OVERPAYMENT` con diálogo) y `a11y.spec.ts` (axe con etiquetas WCAG 2.0/2.1 A y AA en `/login`, `/`, catálogo, ficha, carrito, cotizaciones, órdenes y facturas, sin violaciones serias ni críticas). Contract tests en `src/lib/api/contract.test.ts` (28 operaciones del portal contra `docs/api/openapi.json`: existencia, `operationId` y rutas en `schema.d.ts`); **77 Vitest + 16 E2E verdes**; `npm run test:e2e` y job `e2e` en `.github/workflows/portal.yml`.

**Pruebas por nivel:** Vitest + Testing Library (componentes y permisos), MSW (API simulada), Playwright (flujos E2E), axe-core (accesibilidad). El CI del portal corre en cada PR y el job de E2E se ejecuta contra el backend real en compose.

---

## 7. Impacto en el plan y en los 90 días

| Concepto | Antes | Con el portal |
|---|---|---|
| Paquetes | 51 (WF-01…WF-51) | **59** (51 + FE-01…FE-08) |
| Sesiones | 160 | **192** (160 + 32) |
| Gates | 9 (G0…G8) | **10** (G0…G8 + G9) |
| Capacidad de 13 semanas (15 S/semana) | 195 → holgura 35 (18 %) | 195 → holgura **3 (1,5 %)** si se meten las 192 |

**192 sesiones en 195 de capacidad no es un plan: es un riesgo.** Con una sola persona hay dos salidas honestas:

- **A — Extender el horizonte a 16 semanas (≈112 días):** 240 S de capacidad, 192 usadas, **48 S de holgura (20 %)**. Es la opción recomendada y la que usan `06` §10 y `07` §5.
- **B — 90 días exactos:** se difieren E13 (copiloto, 15 S) y E11 (logística, 5 S) al mes 4; quedan **172 S en 195**, con **23 S de holgura (11,8 %)**. El portal completo, hasta factura, sí entra.

| Ventana (plan A) | Semanas | Contenido | Sesiones | Acumulado | Capacidad |
|---|---|---|---|---|---|
| S1–S3 | 1–3 | E1, E4, E2, FE-01 | 34 | 34 | 45 |
| S4–S6 | 4–6 | E3, E5, FE-02 | 28 | 62 | 90 |
| S7–S9 | 7–9 | E6, E7, FE-03, FE-04 | 27 | 89 | 135 |
| S10–S12 | 10–12 | E8, E9, FE-05, FE-06 | 34 | 123 | 180 |
| S13–S16 | 13–16 | E10, E11, E12, E13, E14, FE-07, FE-08 | 69 | 192 | 240 |
| Holgura | — | — | 48 | — | — |

---

## 8. Riesgos y mitigaciones

| Riesgo | Señal temprana | Mitigación |
|---|---|---|
| Deriva entre API y UI | El OpenAPI cambia y la UI falla en runtime | Tipos generados desde `docs/api/openapi.json` en CI; el build falla si el contrato cambia sin regenerar |
| Tokens expuestos (XSS) | Token en `localStorage` o en la URL | Cookie `httpOnly` + `Secure` + `SameSite`; CSP estricta; prueba que busca `localStorage` en el bundle |
| Lógica de negocio en el cliente | Un total que no coincide con el API | El portal solo formatea; prueba E2E de que el total mostrado es el del API |
| Doble envío de orden | Dos órdenes tras doble clic o reintento | `Idempotency-Key` por intención; E2E de doble clic |
| Permisos solo en la UI | Un `403` inesperado en producción | La UI oculta, el backend decide; matriz rol × acción en E2E |
| Accesibilidad como añadido | axe con violaciones al final | axe en CI desde FE-01; AA como DoD |
| Portal que llega tarde | Backend listo sin interfaz | FE intercalado desde E4; el portal del reseller es parte del gate de demo |

---

## 9. Cómo defenderlo en dos minutos

1. **El encuadre:** «El marketplace no se usa por Swagger. El comprador, el aprobador y el vendedor trabajan en un portal; por eso el frontend es un track del plan, no un anexo.»
2. **La arquitectura:** «Next.js + TypeScript con un BFF-lite: el token vive en una cookie `httpOnly`, el navegador nunca lo ve y no hay lógica de negocio en el cliente; los tipos salen del OpenAPI, así que la UI no puede divergir del contrato.»
3. **Las garantías:** «El portal no calcula precios ni permisos: muestra el desglose del servidor, respeta `ETag`/`If-Match`, manda `Idempotency-Key` en la orden y muestra `code` + `correlationId` cuando algo falla.»
4. **El número:** «Ocho paquetes, 32 sesiones, un gate G9. Con una sola persona, 192 sesiones no caben con holgura en 13 semanas: o 16 semanas con 20 % de holgura, o 90 días difiriendo copiloto y logística. Lo digo antes de que lo descubra el calendario.»

---

## 10. E2E, accesibilidad, contrato y matriz rol × acción (FE-07)

La suite vive en `frontend/e2e/` y se ejecuta con `npm run test:e2e` (Playwright 1.66 + `@axe-core/playwright` 4.14 + Chromium) después de `npm run build`. Playwright levanta dos servidores con `webServer`: el backend simulado `e2e/stub-backend.mjs` (puerto 4010) y el portal en `next start -p 3100` con `NEXSYS_AUTH_MODE=local` apuntando al stub. El stub **no reemplaza al `marketplace-core`**: habla su mismo contrato HTTP (`/api/v1`), reproduce la máquina de estados de cotización, orden y factura, devuelve `ProblemDetail` con `code` y `correlationId` y expone tres controles de prueba bajo `/api/v1/_e2e/*` (forzar estado de una orden, pisar la versión de una cotización y contar recursos). Contra el backend real en compose queda pendiente para FE-08.

| Spec | Qué cubre |
|---|---|
| `portal.spec.ts` | Flujo feliz de G9 completo por la interfaz: login → catálogo → ficha de SKU → precio (`finalPrice` tal como lo da el API) → carrito → cotización → aprobación → envío → aceptación → doble clic en «Crear orden» (una sola orden por `Idempotency-Key`) → confirmar → listado y detalle de factura → pago parcial con `Idempotency-Key` → nota crédito |
| `errors.spec.ts` | Matriz rol × acción de navegación (siete roles), SALES sin botones de aprobar y `403` en el API, ADMIN con aprobar/rechazar, `403` de VIEWER en facturas con `NOT_AUTHORIZED` y `correlationId`, `409` con `ConflictDialog` y recarga, `412` con `ProblemAlert` en la cotización y reintento tras recargar, `422 OVERPAYMENT` con `ConflictDialog` |
| `a11y.spec.ts` | axe (WCAG 2.0/2.1 A y AA) sin violaciones serias ni críticas en `/login` sin sesión y en `/`, catálogo, ficha, carrito, cotizaciones, órdenes y facturas con sesión |
| `src/lib/api/contract.test.ts` | Contract tests de Vitest: las 28 operaciones que llama el portal existen en `docs/api/openapi.json` con su método, tienen `operationId` y su ruta está en `schema.d.ts` (sin duplicados) |

### Matriz rol × acción (navegación y acciones del portal)

La fuente de verdad de la autorización es el backend (`PermissionCatalog` y `@RequiresPolicy`); la UI solo oculta lo que el rol no puede usar. Esta es la matriz que fija el E2E:

| Recurso / acción | ADMIN | SALES_MANAGER | SALES | FINANCE | RESELLER | VIEWER | PLATFORM_ADMIN |
|---|---|---|---|---|---|---|---|
| Secciones del inicio (`nav.ts`) | catálogo, cotizaciones, órdenes, facturas, administración | catálogo, cotizaciones, órdenes, facturas | catálogo, cotizaciones, órdenes, facturas | catálogo, órdenes, facturas | catálogo, cotizaciones, órdenes, facturas | catálogo, cotizaciones, facturas | catálogo |
| Pedir aprobación / cancelar / enviar / aceptar / convertir cotización | sí | sí | sí | no (oculta) | sí | no | no |
| Aprobar o rechazar cotización | sí | sí | no (oculta; API 403) | no | no | no | no |
| Confirmar o cancelar orden | sí | sí | sí | no | no | no | no |
| Leer facturas | sí | sí | sí | sí | según permiso `invoice:read` | según permiso `invoice:read` (API 403 en el stub) | no |
| Registrar pago / emitir nota crédito | sí | no | no | sí | no | no | no |

> Nota de honestidad de la matriz: `RESELLER` y `VIEWER` ven el enlace a Facturas por `ROLE_SECTIONS`, pero la matriz de permisos del backend no les da `invoice:read`; el E2E fija que VIEWER recibe `403 NOT_AUTHORIZED` con su `correlationId`. Es una deuda declarada de UX (ocultar el enlace o conceder el permiso) que se resuelve con la matriz definitiva de FE-08.

