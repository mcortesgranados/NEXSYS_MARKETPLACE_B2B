# Progreso de implementación — Marketplace B2B Nexsys

> **Este es el archivo único para seguir el avance en %.** Se actualiza al cerrar cada bloque de trabajo, junto con `AI_CONTEXT.md` §7 y el diario del agente. La referencia del plan es `docs/06_plan_implementacion_detallado.md` (§4 etapas y gates, §5–§8 paquetes, §3.2 DoD).

- **Vista HTML:** `docs/progreso_implementacion.html` (tarjeta 13 del índice), generada desde este archivo con `python scripts\build_docs.py`.
- **Última actualización:** 2026-12-26 (cierre de **WF-11**: publicación `DRAFT → PUBLISHED` con `ProductPublished`, búsqueda con `q`/`attrs`/categoría/fabricante y `facets`/`eligibleCount`, elegibilidad por partner contra autorización (WF-05) y contrato activo (WF-08), `V7_2` con `search_text` e índice GIN trigram, p95 94 ms con 10.000 SKU; **E3 cerrada** y **gate G1 verde**).
- **Línea base de código:** commit `19df7da`; backend: `mvn -B -o verify` con PostgreSQL real **290 pruebas, 0 fallos, 0 errores, 0 omitidas**; portal: `npm run test` **34 pruebas**, `lint`, `typecheck` y `build` verdes.
- **Estado:** alcance total: **59 paquetes** (51 WF de backend + 8 FE de portal), **192 sesiones** (160 + 32) y **10 gates** (G0–G9). E1, E4, E2 y E3 cerradas con sus gates G0, G2 y G1 verdes; track FE iniciado (FE-01); siguiente bloque: E5 + FE-02 (pricing y catálogo del portal).

---

## 1. Cómo se calcula el %

| Indicador | Fórmula | Fuente |
|---|---|---|
| **% sesiones cerradas** | Σ S de etapas con gate verde + Σ S de paquetes cerrados fuera de esas etapas cuando el plan les asigna S explícita (hoy WF-12 = 3, WF-26 = 4, WF-29 = 3, WF-30 = 4 según `06` §6 y §9.1) ÷ **192** (160 backend + 32 frontend) | `06` §4 y §9.1 |
| **% paquetes cerrados** | Paquetes cerrados (WF + FE) ÷ **59** (51 WF + 8 FE) | `06` §4, §4.1 |
| **% etapas cerradas** | Etapas con gate verde ÷ **14** | `06` §4 |
| **% gates verdes** | Gates con evidencia en verde ÷ **10** (G0…G9) | `06` §4 |

**Reglas:**

- Un WF está **cerrado** solo si cumple el DoD de `06` §3.2: `mvn -B -o verify` verde con PostgreSQL real, pruebas de aceptación superadas, migración Flyway, eventos y contrato OpenAPI, documentación al día y entrada en `AI_CONTEXT.md` §7.
- Un WF **en curso** no suma al %; se declara aparte.
- Al cerrar una etapa se suma su S completa; si un paquete de una etapa cerrada no estuviera hecho, la etapa no está cerrada.
- Los porcentajes se redondean a un decimal.

---

## 2. Tablero al día de hoy

| Indicador | Valor | % |
|---|---|---|
| Sesiones cerradas | 54 de 192 | **28,1 %** |
| Paquetes cerrados | 18 de 59 | **30,5 %** |
| Etapas cerradas | 4 de 14 (E1, E4, E2, E3) | **28,6 %** |
| Gates verdes | 3 de 10 (G0, G2, G1) | **30,0 %** |
| Track FE (portal) | 1 de 8 paquetes · 4 de 32 S · G9 pendiente | **12,5 %** |
| Pruebas | 290 backend (Maven) + 34 portal (Vitest), 0 fallos, 0 omitidas | — |
| En curso | Ningún paquete abierto; siguiente bloque: E5 + FE-02 (WF-15…18 pricing y catálogo del portal) | — |
| Rebanada R2 | 11 de 11 S (WF-26 + WF-29 + WF-30 cerrados) | **100 %** |

**Cierre de referencia:** Corte A y Corte B (R2) al 100 % (21 S) más E4 completa (8 S), FE-01 (4 S), E2 completa (WF-05 3 S + WF-06 2 S + WF-07 3 S + WF-08 4 S = 12 S) y E3 completa (WF-09 2 S + WF-10 4 S + WF-11 3 S = 9 S) = **54 de 192 sesiones (28,1 %)** y **18 de 59 paquetes (30,5 %)**. Siguiente hito: E5 + FE-02 (19 S) → 73 S (38,0 %), 23 paquetes (39,0 %), gate G3.

---

## 3. Etapas (orden de ejecución E1 → E4 → E2 → E3 → E5…)

| # | Etapa | Nombre | Paquetes | S | S cerradas | % etapa | Gate | Estado |
|---|---|---|---|---|---|---|---|---|
| 1 | E1 | Plataforma y contrato técnico | WF-01…04 | 10 | 10 | 100 % | G0 | **Cerrada** |
| 2 | E4 | Identidad, autorización y auditoría | WF-12…14 | 8 | 8 | 100 % | G2 | **Cerrada** |
| 3 | E2 | Red comercial | WF-05…08 | 12 | 12 | 100 % | G1 | **Cerrada** (26-dic: WF-05, WF-06, WF-07 y WF-08; su gate G1 se evidencia con E3) |
| 4 | E3 | Catálogo y publicación | WF-09…11 | 9 | 9 | 100 % | G1 | **Cerrada** (26-dic: WF-09, WF-10 y WF-11; cierra G1) |
| 5 | E5 | Pricing Engine y descuentos | WF-15…18 | 15 | 0 | 0 % | G3 | Pendiente |
| 6 | E6 | Inventario y disponibilidad | WF-19…21 | 8 | 0 | 0 % | G3 | Pendiente |
| 7 | E7 | Carrito, cotización e idempotencia HTTP | WF-22…24, WF-29 | 11 | 3 | 27,3 % | G4 | En curso (WF-29) |
| 8 | E8 | Orden, crédito y consistencia | WF-25…28, WF-30 | 17 | 8 | 47,1 % | G4 | En curso (WF-26 y WF-30 cerrados) |
| 9 | E9 | Facturación | WF-31…33 | 9 | 0 | 0 % | G5 | Pendiente |
| 10 | E10 | Suscripciones y renovaciones | WF-34…37 | 15 | 0 | 0 % | G5 | Pendiente |
| 11 | E11 | Logística y fulfillment | WF-38…39 | 5 | 0 | 0 % | G6 | Pendiente |
| 12 | E12 | Integraciones ERP, CRM y fabricantes | WF-40…43 | 14 | 0 | 0 % | G6 | Pendiente |
| 13 | E13 | Copiloto de ventas con IA | WF-44…47 | 15 | 0 | 0 % | G7 | Pendiente |
| 14 | E14 | Operación, CI/CD y continuidad | WF-48…51 | 12 | 0 | 0 % | G8 | Pendiente |
| — | FE | Portal del reseller (frontend, transversal) | FE-01…08 | 32 | 4 | 12,5 % | G9 | En curso (FE-01 cerrado) |
| | | **Total** | **59** | **192** | **54** | **28,1 %** | **3 de 10** | | |

Nota: E4 muestra 8 S cerradas de 8 (WF-12 3 S + WF-13 3 S + WF-14 2 S), FE 4 de 32 (FE-01) y E2 12 de 12 (WF-05 3 S + WF-06 2 S + WF-07 3 S + WF-08 4 S); WF-29 (3 S) es de E7 y WF-26 (4 S) + WF-30 (4 S) son de E8, cerrados antes de completar su etapa, por eso E7 muestra 3 S cerradas y E8 muestra 8 S cerradas. La suma de S cerradas de la tabla es 10 + 8 + 12 + 9 + 4 + 3 + 8 = 54, que coincide con el tablero de §2 (54 de 192). E3 está completa con 9 de 9 S (WF-09 2 S + WF-10 4 S + WF-11 3 S) y su gate G1 («red comercial y catálogo publicados: la búsqueda de SKU autorizados del partner») queda verde: `GET /api/v1/catalog/search` devuelve solo SKU de fabricantes con autorización vigente y contrato activo, y un partner sin autorización recibe vacío (no `403`).

---

## 4. Paquetes por etapa

Leyenda: `[x]` cerrado · `[~]` en curso · `[ ]` pendiente.

### E1 — Plataforma y contrato técnico · 10 S · gate G0 — cerrada

- [x] WF-01 · Arnés de calidad y arquitectura
- [x] WF-02 · Contrato de API y errores
- [x] WF-03 · Esquema transversal de robustez (outbox, inbox, idempotencia, auditoría)
- [x] WF-04 · Tenancy, RLS y ciclo de vida

### E4 — Identidad, autorización y auditoría · 8 S · gate G2

- [x] WF-12 · Identidad, roles y credenciales (`V8`, parte 1) — resource server OAuth2/JWT, `/me`, RBAC `ADMIN`/`PLATFORM_ADMIN`, revocación por `token_version`, credenciales de API con BCrypt y rotación; 27 pruebas nuevas
- [x] WF-13 · Autorización por política y por atributo (`V8_1`, parte 2) — `access_policy` con RLS, `PermissionCatalog` (matriz rol × acción), `PolicyEvaluator` (DENY gana; por defecto denegar), `@RequiresPolicy` + `AuthorizationAspect`, `403 NOT_AUTHORIZED` frente a `403 FORBIDDEN`, auditoría del intento, `429` con `Retry-After` y aislamiento por endpoint; 58 pruebas nuevas
- [x] WF-14 · Auditoría íntegra con cadena de hash (`V8_2`, parte 3) — `AuditChainService` (secuencia con `FOR UPDATE` en `audit_chain_head`, `hash = SHA-256(prev ‖ … ‖ correlation_id)`), `@Audited` + `AuditAspect`, `AuditChainVerifier` (`SEQUENCE_GAP`/`LINK_MISMATCH`/`HASH_MISMATCH`/`HEAD_MISMATCH`), `POST /api/v1/audit/verify`, `GET /api/v1/audit-events` paginado con filtros, job diario `audit-chain-verify` y triggers `append-only`/`monotonic`; 13 pruebas nuevas

### E2 — Red comercial · 12 S · gate G1

- [x] WF-05 · Fabricantes, programas y autorizaciones (`V4`, parte 1) — `Manufacturer` + `ManufacturerProgram` + `ManufacturerAuthorization` + `Certification` con RLS, `AuthorizationPolicy.isAuthorized(...)` con `Clock` inyectado y `403 NOT_AUTHORIZED`, eventos `ManufacturerRegistered`/`AuthorizationGranted`/`AuthorizationRevoked` en outbox, `@Audited` en los comandos, 6 endpoints en `/api/v1/manufacturers`, `scripts/seed-dev.sql` idempotente y 12 pruebas nuevas
- [x] WF-06 · Proveedores, productos de proveedor y costos (`V4_1`) — `Supplier`, `SupplierProduct` y `SupplierPurchaseOrder` con RLS, `SupplierCatalogService` (`SupplierDeactivated` en outbox, `@Audited`), `409 SUPPLIER_INACTIVE`, `SupplierPublicView` sin `unitCost`/`supplierSku`/`leadTimeDays` (contrato JSON probado), 6 endpoints en `/api/v1/suppliers` y 5 pruebas nuevas
- [x] WF-07 · Partners, clientes finales y crédito (`V5`) — `partner` ampliado (`parent_id`, `territory`, `segment`, `payment_terms`, `risk_status`), `partner_contact`, `partner_address` (inmutable) y `end_customer` con RLS; `CreditProfile.canOrder(amount, currency)`; `422 INVALID_CREDIT_LIMIT`; eventos `PartnerRegistered`/`PartnerBlocked`/`CreditLimitChanged`; `PartnerActorAttributesResolver` real; 8 endpoints; 10 pruebas nuevas
- [x] WF-08 · Contratos, reglas y compromisos (`V6`) — `contract`, `contract_rule` y `contract_commitment` con RLS; `Contract` (`DRAFT → ACTIVE → SUSPENDED → ACTIVE`, `EXPIRED`/`TERMINATED` no vuelven, `409 ILLEGAL_STATE_TRANSITION`), `ContractRule` (especificidad SKU > PRODUCT > CATEGORY > MANUFACTURER), `ContractCommitment` (solo acumula; `MET` al mínimo; negativo `400`; `CLOSED` `409`), `ContractEvaluator.applicableRules(...)` (prioridad, especificidad, id; contrato vencido sin reglas); eventos `ContractSigned`/`ContractActivated`/`ContractExpired`; `CONTRACT_READ`/`CONTRACT_WRITE`; 10 endpoints en `/api/v1/contracts`; `V1_1` arregla el orden de migraciones en base nueva; 12 pruebas nuevas

### E3 — Catálogo y publicación · 9 S · gate G1

- [x] WF-09 · Catálogo, categorías y atributos (`V7`, parte 1) — `catalog`, `category` (árbol por catálogo con `path` materializado, único por catálogo) y `product_attribute` (definiciones por catálogo: `code`, `name`, `type`, `unit`, `filterable`) con RLS en las tres; `product.catalog_id` (nullable → backfill → `NOT NULL`, FK compuesta a `catalog`); `Catalog`, `Category` (`slug` con acentos y guiones, `moveTo` con `422 CATEGORY_CYCLE` si el destino es ella misma o un descendiente, `deactivate`/`activate`, `acceptsPublishedProducts`), `ProductAttribute`; `CatalogService` con outbox `CatalogCreated` y `CategoryCreated`, `@Audited` en los seis comandos y recálculo del subárbol al mover (`substring`/`concat`); `409 ILLEGAL_STATE_TRANSITION` al desactivar una categoría con productos `PUBLISHED` o crear hijas bajo una `INACTIVE`; `CATALOG_WRITE` (ADMIN, SALES_MANAGER) y `catalog:read` para el resto; `ErrorCode.CATEGORY_CYCLE` (422); 9 endpoints (`/api/v1/catalogs`, `/catalogs/{id}/categories`, `/categories/{id}/move|deactivate|activate`, `/attributes`); seed con catálogo demo, 3 categorías y 3 atributos; 11 pruebas nuevas (263 verdes)
- [x] WF-10 · Producto, SKU y variantes (`V7_1`, parte 2) — `V7_1__catalog_products.sql`: `product` (`published_at`, `updated_at`), `sku` (`uom`, `tax_category`, `license_type`, `attributes` jsonb; `sku_code` único por tenant en vez de global) y `sku_attribute_value` (valor y `normalized_value` con índice GIN trigram) más `bundle`, `bundle_item`, `product_document` y `product_equivalence`, con RLS en las cinco tablas nuevas; `Product` (`addSku` con regla de `termMonths` en `CLOUD`, `requireSku`, `activateSku`, `archiveSku` que impide dejar sin SKU activo un producto publicado, `updateSku`, `publish()` → `409 PRODUCT_WITHOUT_ACTIVE_SKU`, `archive()`), `Sku` (`uom`, `taxCategory`, `licenseType`, `termMonths`, `attributes`, `activate`/`archive`, `@Version`, código único por tenant), `Bundle`/`BundleItem`/`BundleGraph` (`422 BUNDLE_CYCLE` directo y transitivo), `ProductDocument`, `ProductEquivalence`, `AttributeValueNormalizer` (NUMBER `16.0`→`16`, BOOLEAN, TEXT/ENUM sin acentos); `ProductService` con outbox `SkuCreated`/`SkuUpdated`/`ProductArchived`, `@Audited` en diez comandos, `409 CONCURRENT_MODIFICATION` por `version` obsoleta y `ManufacturerQueryPort` (JDBC) para validar fabricante activo; `ErrorCode` `PRODUCT_WITHOUT_ACTIVE_SKU` (409), `BUNDLE_CYCLE` (422), `SUBSCRIPTION_TERM_REQUIRED` (422); `ProductController` (13 operaciones: `/products`, `/products/{id}`, `/products/{id}/skus`, `PUT /skus/{id}`, `/skus/{id}/activate|archive|equivalences`, `/products/{id}/archive|bundles|documents`, `/bundles/{id}/items`); seed con producto `PUBLISHED`, un SKU y dos atributos normalizados; 10 pruebas nuevas (273 verdes)
- [x] WF-11 · Publicación, búsqueda y elegibilidad por partner (`V7_2`, parte 3) — `V7_2__catalog_search.sql` (`product.search_text` normalizado con backfill e índice GIN trigram `idx_product_search_text_trgm`; índices de apoyo por fabricante/categoría/SKU), `SearchText` + `Product.searchText` recalculado en cada mutación, `PartnerEligibilitySpec` (autorización vigente de WF-05 **y** contrato activo de WF-08, con `*` comodín y partner no `ACTIVE` → vacío), `CatalogSearchQuery`/`CatalogSearchHit`/`CatalogSearchResult`/`CatalogSearchPort`, `JdbcPartnerEligibilityAdapter` y `JdbcCatalogSearchAdapter` (texto por tokens con `LIKE` sobre trigram, `attrs` normalizados con semántica AND, categoría con subárbol, fabricante, paginación, `facets` por atributo `filterable` solo del conjunto elegible y `countEligible`), `ProductPublicationService.publish` (`DRAFT → PUBLISHED`, `409 PRODUCT_WITHOUT_ACTIVE_SKU` sin SKU activo, `409 ILLEGAL_STATE_TRANSITION` con categoría `INACTIVE`/archivado/ya publicado, `@Audited` y `ProductPublished` en outbox), `CatalogQueryService.search` (`404` partner/categoría ajenos, `400 VALIDATION_FAILED` por `attrs`/`page`/`size`), `POST /api/v1/products/{id}/publish` y `GET /api/v1/catalog/search` (72 operaciones OpenAPI); seed con `search_text` y `ANALYZE`; 17 pruebas nuevas (290 verdes) incluida la medición con 10.000 SKU: mediana 60,2 ms, p95 94,0 ms < 300 ms

### E5 — Pricing Engine y descuentos · 15 S · gate G3

- [ ] WF-15 · Cálculo determinista de precio (`V9`)
- [ ] WF-16 · Resolución de lista, reglas y precedencia
- [ ] WF-17 · Descuentos, promociones y aprobaciones (`V10`)
- [ ] WF-18 · Moneda, impuestos y redondeo (`V11`)

### E6 — Inventario y disponibilidad · 8 S · gate G3

- [ ] WF-19 · Stock, movimientos y ATP (`V12`)
- [ ] WF-20 · Reservas de stock
- [ ] WF-21 · Backorder y liberación al vencer

### E7 — Carrito, cotización e idempotencia HTTP · 11 S · gate G4

- [ ] WF-22 · Carrito (`V13`)
- [ ] WF-23 · Cotización versionada
- [ ] WF-24 · Estados, envío, aceptación, rechazo y conversión
- [x] WF-29 · Idempotencia HTTP (3 S)

### E8 — Orden, crédito y consistencia · 17 S · gate G4

- [ ] WF-25 · Conversión de cotización a orden
- [x] WF-26 · Orden (`SalesOrder`, máquina de estados, idempotencia) (4 S)
- [ ] WF-27 · Crédito y cupo (`credit_account`)
- [ ] WF-28 · Orden de compra y asignación
- [x] WF-30 · Outbox: relay, sweeper, inbox y replay (4 S) — `V14_2`, sobre con `aggregateVersion`/`correlationId`/`causationId`, reclamo ordenado por agregado y 6 pruebas de integración PostgreSQL

### E9 — Facturación · 9 S · gate G5

- [ ] WF-31 · Factura y líneas (`V15`)
- [ ] WF-32 · Notas crédito
- [ ] WF-33 · Pagos y aplicación

### E10 — Suscripciones y renovaciones · 15 S · gate G5

- [ ] WF-34 · Suscripciones (`V16`)
- [ ] WF-35 · Asientos y cambios
- [ ] WF-36 · Renovaciones, prorrateo y cancelación
- [ ] WF-37 · Aprovisionamiento y entitlement

### E11 — Logística y fulfillment · 5 S · gate G6

- [ ] WF-38 · Envíos y seriales
- [ ] WF-39 · RMA y devoluciones

### E12 — Integraciones ERP, CRM y fabricantes · 14 S · gate G6

- [ ] WF-40 · Marco de integración, contratos de eventos y DLQ
- [ ] WF-41 · Integración ERP (`erp-integration/`)
- [ ] WF-42 · Integración CRM
- [ ] WF-43 · Integración con fabricantes

### E13 — Copiloto de ventas con IA · 15 S · gate G7

- [ ] WF-44 · Servicio FastAPI, `ToolClient` y 9 tools de lectura (`ai-copilot/`)
- [ ] WF-45 · RAG con citas sobre pgvector
- [ ] WF-46 · `draft_quote` y borrador con confirmación humana
- [ ] WF-47 · Golden set, evaluación, red teaming y gobernanza

### FE — Portal del reseller (frontend) · 32 S · gate G9

- [x] FE-01 · Base del portal: Next.js + TS, OIDC PKCE, BFF-lite con cookie `httpOnly`, `/me`, navegación por rol, CI (depende de E4) — `frontend/`: Next.js 16.5.3 + React 19 + TS 5.9 + Tailwind 4; `/login`, `/` y placeholders por sección; `api/auth/{login,callback,local,logout}` y `api/bff/[...path]`; tipos desde `docs/api/openapi.json`; `ProblemAlert` con `code` + `correlationId`; i18n es/en; 34 pruebas Vitest; CI `.github/workflows/portal.yml`
- [ ] FE-02 · Catálogo y ficha de SKU: búsqueda, filtros, precio con desglose, disponibilidad con `observedAt` (depende de E3, E5)
- [ ] FE-03 · Precio explicable y carrito: desglose de 7 pasos, vigencia, moneda, recálculo, expiración (depende de E7)
- [ ] FE-04 · Cotizaciones versionadas y descuentos: versiones, enviar/aceptar/rechazar/cancelar con `If-Match`, aprobación (depende de E7, E5, E4)
- [ ] FE-05 · Orden: crear con `Idempotency-Key`, confirmar, cancelar, diálogos `409`/`412`/`422` (depende de E8)
- [ ] FE-06 · Facturación: lista y detalle, impuestos, totales, notas crédito (depende de E9)
- [ ] FE-07 · E2E (Playwright), accesibilidad (axe), contrato OpenAPI, matriz rol × acción (depende de FE-01…FE-06)
- [ ] FE-08 · Operación del portal: compose, web-vitals, `correlationId`, runbooks y guía de demo (depende de FE-07, E14)

> El portal es el único frontend del primer corte (`docs/11_frontend_portal.md`); la consola de operaciones, el copiloto en UI, suscripciones y logística en pantalla quedan fuera.

### E14 — Operación, CI/CD y continuidad · 12 S · gate G8

- [ ] WF-48 · Docker Compose, seed y CI
- [ ] WF-49 · Observabilidad y dashboards
- [ ] WF-50 · Carga, SLO y presupuesto de error
- [ ] WF-51 · Runbooks, continuidad y simulación de fuga entre tenants

---

## 5. Bitácora de avance (lo más reciente primero)

| Fecha | Bloque | S cerradas | Paquetes | Evidencia | % sesiones | % paquetes |
|---|---|---|---|---|---|---|
| 2026-12-26 | WF-11 (E3): publicación, búsqueda y elegibilidad por partner — **cierra E3 y el gate G1** | +3 | +1 | `V7_2__catalog_search.sql`: `product.search_text` (normalizado, backfill por `translate`/`regexp_replace`, `CHECK` ≤ 1000) e índice GIN trigram `idx_product_search_text_trgm`; índices `idx_product_tenant_manufacturer`, `idx_product_tenant_category` y `idx_sku_tenant_product_status`. Dominio `catalog`: `SearchText` (`normalize`, `tokens`, `compose`) y `Product.searchText` recalculado en cada mutación (`touch()`; el SKU archivado sale del texto); `PartnerSnapshot`, `PartnerAuthorizationSnapshot`, `PartnerContractSnapshot`, `PartnerEligibilityPort` y `PartnerEligibilitySpec` (autorización vigente de WF-05 con `*` comodín **y** contrato `ACTIVE` vigente de WF-08; partner no `ACTIVE` → vacío); `CatalogSearchQuery`/`CatalogSearchHit`/`CatalogSearchResult`/`CatalogSearchPort`. Infraestructura: `JdbcPartnerEligibilityAdapter` (SQL sobre `partner`, `manufacturer_authorization` y `contract`) y `JdbcCatalogSearchAdapter` (SKU `ACTIVE` de productos `PUBLISHED` de fabricantes elegibles; `q` por tokens con `LIKE '%token%'` sobre `search_text`; `attrs` como `exists` por `sku_attribute_value` normalizado; categoría por `path` y subárbol; fabricante; paginación; `facets` por atributo `filterable` sobre el conjunto elegible y filtrado; `countEligible` sin filtros; si no hay fabricantes elegibles devuelve vacío sin tocar la base). Aplicación: `ProductPublicationService.publish` (`DRAFT → PUBLISHED`; categoría `INACTIVE` → `409 ILLEGAL_STATE_TRANSITION`, sin SKU activo → `409 PRODUCT_WITHOUT_ACTIVE_SKU`; `@Audited('ProductPublished')` + evento `ProductPublished` en outbox con `publishedAt`, `skuCount`, `activeSkuCount` y `skuIds`); `CatalogQueryService.search` (`partnerId` obligatorio, `page` ≥ 0, `size` 1..100, elegibilidad recalculada con el `Clock` en cada búsqueda, `404` si partner o categoría no son del tenant, `attrs` con `512.0` → `512` y `Convertible` → `convertible`). API: `POST /api/v1/products/{id}/publish` (ADMIN/SALES_MANAGER + `catalog:write`) y `GET /api/v1/catalog/search` (`catalog:read`; partner sin autorización → `200` con `items` vacío, `eligibleCount` 0 y `facets` vacío, no `403`); `docs/api/openapi.json`: 72 operaciones. Seed: `search_text` del producto demo y `ANALYZE` de las tablas del catálogo. Pruebas: `PartnerEligibilitySpecTest` 7, `SearchTextTest` 4, `CatalogSearchApiTest` 3 (H2), `CatalogSearchPostgresTest` 2 (RLS de `search_text`, escritura cruzada rechazada, índice trigram, elegibilidad que se vacía al revocar la autorización o terminar el contrato) y `CatalogSearchPerformancePostgresTest` 1 (2.500 productos × 4 SKU: mediana 60,2 ms, **p95 94,0 ms** < 300 ms). `mvn -B -o verify` con PostgreSQL real: **290 pruebas, 0 fallos, 0 errores, 0 omitidas**; commit `5043a41`. Tropiezos: paréntesis de más en el `UPDATE` de `V7_2`; la primera corrida del test de rendimiento quedó colgada en la primera búsqueda (se canceló con `pg_cancel_backend`) porque la carga masiva no tenía estadísticas todavía (autovacuum analizó 3–4 min después) → el test ejecuta `ANALYZE` tras la carga y el seed también; un `insert ... select` en la prueba de escritura cruzada no fallaba porque la RLS ocultaba la fila del `select` (se pasó a `values` con el id del atributo). Límites: `facets` solo de atributos filtrables y no disyuntivas; `q` por subcadena (sin sinónimos, stemming ni ranking); ENUM sin opciones cerradas; `partnerId` explícito (no se deduce del actor); la elegibilidad replica reglas de WF-05/WF-08 en SQL del catálogo. | 28,1 % | 30,5 % |
| 2026-12-26 | WF-10 (E3): producto, SKU y variantes | +4 | +1 | `V7_1__catalog_products.sql`: `product` (`published_at`, `updated_at`), `sku` (`uom`, `tax_category`, `license_type`, `attributes` jsonb; `sku_code` único por tenant en lugar de global), `sku_attribute_value` (`raw_value`, `normalized_value`, único por SKU y atributo, índice GIN trigram `idx_sku_attribute_value_normalized_trgm` con `pg_trgm`), `bundle`, `bundle_item`, `product_document` (DATASHEET/MANUAL/POLICY/CERTIFICATE) y `product_equivalence` (ALTERNATIVE/UPGRADE/ACCESSORY, sin auto-equivalencia) con RLS en las cinco tablas nuevas. Dominio `catalog`: `Product` (`addSku` con `termMonths` obligatorio en `CLOUD`, `requireSku`, `activateSku`, `archiveSku` → `409` si deja sin SKU activo un producto publicado, `updateSku`, `publish()` → `409 PRODUCT_WITHOUT_ACTIVE_SKU`, `archive()`, `publishedAt`/`updatedAt`), `Sku` (`uom` `UNIT` por defecto, `taxCategory`, `licenseType` `PERPETUAL`/`SUBSCRIPTION`/`TRIAL`, `termMonths` obligatorio en suscripción/prueba → `422 SUBSCRIPTION_TERM_REQUIRED`, `attributes`, `activate`/`archive`, `@Version`, código único por tenant), `Bundle`/`BundleItem`/`BundleGraph` (`422 BUNDLE_CYCLE` directo o transitivo), `ProductDocument`, `ProductEquivalence`, `SkuAttributeValue`, `AttributeValueNormalizer` (NUMBER canónico `16.0 → 16`, BOOLEAN `true`/`false`, TEXT/ENUM en minúsculas sin acentos), `ProductType.SERVICE`; puertos `SkuRepository`, `BundleRepository`, `ProductDocumentRepository`, `ProductEquivalenceRepository`, `SkuAttributeValueRepository`, `ManufacturerQueryPort` (adaptador JDBC sobre `manufacturer`) y adaptadores JPA. `ProductService`: `createProduct` (catálogo del tenant, fabricante activo, categoría del catálogo), `getProduct`, `listProducts` (filtros opcionales), `addSku` (resuelve atributos del catálogo y guarda `sku_attribute_value`), `updateSku` (`409 CONCURRENT_MODIFICATION` si `version` no coincide; `attributes` nulo conserva, mapa reemplaza), `activateSku`, `archiveSku`, `archiveProduct` (outbox `ProductArchived`), `createBundle`, `addBundleItem`, `addDocument`, `addEquivalence`, `listEquivalences`; outbox `SkuCreated`/`SkuUpdated`/`ProductArchived`; `@Audited` en diez comandos. `ErrorCode` `PRODUCT_WITHOUT_ACTIVE_SKU` (409), `BUNDLE_CYCLE` (422), `SUBSCRIPTION_TERM_REQUIRED` (422). `ProductController` (`/api/v1`, 13 operaciones). Seed: producto `Laptop Nexsys 14` PUBLISHED con SKU `NEX-LAP14-16-512` y atributos normalizados `ram_gb=16`, `storage_gb=512`. Pruebas `ProductSkuTest` 6, `ProductApiTest` 3 (H2), `ProductPostgresTest` 1 (RLS de las cinco tablas, escritura cruzada, índice trigram, listado con filtros nulos); `mvn -B -o verify` con PostgreSQL real: **273 pruebas, 0 fallos, 0 errores, 0 omitidas**; `docs/api/openapi.json`: 70 operaciones; commit `8c2be0b` | 26,6 % | 28,8 % |
| 2026-12-26 | WF-09 (E3): catálogo, categorías y atributos | +2 | +1 | `V7__catalog_complete.sql`: `catalog` (`name` único por tenant, `status` `ACTIVE`/`INACTIVE`, `default_currency` ISO-3, `default_locale` `es-CO` por defecto, `created_at`, `version`), `category` (`catalog_id`, `parent_id` nullable, `name`, `path` materializado y único por catálogo, `status`, FK compuesta al padre del mismo catálogo, `parent_id <> id`), `product_attribute` (definiciones por catálogo: `code` `^[a-z][a-z0-9_]{1,63}$` único por catálogo, `name`, `type` `TEXT`/`NUMBER`/`BOOLEAN`/`ENUM`, `unit`, `filterable`) con RLS `ENABLE + FORCE + tenant_isolation` en las tres; `product.catalog_id` nullable → backfill → `NOT NULL` con FK compuesta a `catalog (tenant_id, id)`. Dominio `catalog`: `Catalog` (nombre, moneda ISO-3, locale `es\|es-CO`), `Category` (`create` raíz o hija de una `ACTIVE` del mismo catálogo; `slug` sin acentos ni símbolos; `moveTo` devuelve el path anterior y lanza `422 CATEGORY_CYCLE` si el destino es ella misma o un descendiente; `deactivate`/`activate`; `acceptsPublishedProducts`), `ProductAttribute` (`define`), `Product.catalogId`; repositorios y adaptadores JPA (`CategoryJpaRepository.repathDescendants` con `substring`/`concat`). `CatalogService`: `createCatalog` y `createCategory` (outbox `CatalogCreated`/`CategoryCreated`), `listCatalogs`, `listCategories`, `moveCategory` (recálculo del subárbol, `409 CONFLICT` si el path existe), `deactivateCategory` (`409 ILLEGAL_STATE_TRANSITION` con productos `PUBLISHED`), `activateCategory`, `defineAttribute`, `listAttributes`; `@Audited` en los seis comandos (`CategoryMoved`, `CategoryDeactivated`, `CategoryActivated`, `ProductAttributeDefined`). `CATALOG_WRITE` en `PermissionCatalog` (ADMIN, SALES_MANAGER); `ErrorCode.CATEGORY_CYCLE` (422). `CatalogController` (`/api/v1`, 9 operaciones: `POST/GET /catalogs`, `POST/GET /catalogs/{id}/categories`, `POST /categories/{id}/move`, `/deactivate`, `/activate`, `POST/GET /attributes`). Seed: catálogo demo con `Portátiles > Laptops` y `Servidores` más atributos `ram_gb`, `storage_gb` y `form_factor`. Pruebas `CatalogTest` 6, `CatalogApiTest` 3 (H2) y `CatalogPostgresTest` 2 (RLS, escritura cruzada, repath en PostgreSQL); `mvn -B -o verify` con PostgreSQL real: **263 pruebas, 0 fallos, 0 errores, 0 omitidas**; `docs/api/openapi.json`: 57 operaciones; commit `38890b2` | 24,5 % | 27,1 % |
| 2026-12-26 | WF-08 (E2): contratos, reglas y compromisos — **cierra E2** (G1 pendiente de E3) | +4 | +1 | `V6__network_contracts.sql` (`contract` con `code` único por tenant, tipo, estado, moneda, vigencia `valid_to > valid_from`, `payment_terms`, `credit_limit`, `auto_renew`, FK compuesta `(tenant_id, partner_id)` → `partner (tenant_id, id)`; `contract_rule` con tipo, `scope` `SKU`/`PRODUCT`/`CATEGORY`/`MANUFACTURER`, `scope_ref` obligatorio salvo en `MANUFACTURER`, `value_json` jsonb, `priority` 0..1000, `stackable`, único `(tenant_id, contract_id, rule_type, priority)`; `contract_commitment` con periodo, mínimos de cantidad y/o monto, moneda, consumo acumulado y estado `OPEN`/`MET`/`MISSED`/`CLOSED`, único por contrato y `period_start`; RLS `ENABLE + FORCE + tenant_isolation` en las tres). `V1_1__partner_tenant_key.sql` crea `uk_partner_tenant_id (tenant_id, id)` antes de `V4`/`V5`/`V6` y `V14` deja de repetirla: una base nueva aplica las 14 migraciones en orden (antes `V4` fallaba con «no unique constraint matching given keys for referenced table partner»). Dominio `network`: `Contract` (`sign`, `activate` desde `DRAFT`/`SUSPENDED`, `suspend` solo desde `ACTIVE`, `terminate`, `expireIfDue`, `isEffectiveAt`; `EXPIRED`/`TERMINATED` → `ACTIVE` = `409 ILLEGAL_STATE_TRANSITION`), `ContractRule` (`specificity` SKU 4 > PRODUCT 3 > CATEGORY 2 > MANUFACTURER 1; `appliesTo(skuId)` con `TODO(WF-10)` para producto/categoría), `ContractCommitment` (`consume` solo suma y no decrece, `MET` al mínimo, negativo `400`, `CLOSED` `409`), `ContractEvaluator` (contratos `ACTIVE` y vigentes en `onDate`, orden prioridad asc → especificidad desc → id; vencido o suspendido sin reglas), repositorios y adaptadores JPA; bean `contractEvaluator` en `NetworkConfiguration`. `ContractService` (`sign`, `addRule`, `activate` exige ≥ 1 regla, `suspend`, `terminate`, `openCommitment`, `consume`, `applicableRules` con `Clock` y `404` si el partner no es del tenant, `list(partnerId)`, `expireDue`); outbox `ContractSigned`/`ContractActivated`/`ContractExpired`; `@Audited` en los ocho comandos; `CONTRACT_READ`/`CONTRACT_WRITE` en `PermissionCatalog` (ADMIN y SALES_MANAGER escriben; SALES y RESELLER leen). `ContractController` (`/api/v1/contracts`, 10 operaciones: alta, listado, reglas, activar, suspender, terminar, abrir y consumir compromiso, reglas aplicables y `expire-due`); seed con `CTR-DEMO`, regla `DISCOUNT 8%` y compromiso 2026-T1; pruebas `ContractTest` 7, `ContractApiTest` 3, `ContractPostgresTest` 2; `mvn -B -o verify` con PostgreSQL real (55432) sobre base limpia: **252 pruebas, 0 fallos, 0 errores, 0 omitidas**; `docs/api/openapi.json`: 48 operaciones; commit `3785eb4` | 23,4 % | 25,4 % |
| 2026-12-26 | WF-07 (E2): partners, clientes finales y crédito | +3 | +1 | `V5__network_partners.sql` (`partner` += `parent_id`, `territory`, `segment`, `payment_terms`, `risk_status`; `partner_contact`, `partner_address` inmutable, `end_customer` con FK compuesta al reseller; RLS en las tres); dominio `network`: `Partner` con `CreditProfile` (`canOrder(amount, currency)`, `changeCreditLimit`, `block` con riesgo `BLOCKED`), `PartnerContact`, `PartnerAddress`, `EndCustomer`; `PartnerService` (register, contactos, direcciones, block, crédito, clientes finales; outbox `PartnerRegistered`/`PartnerBlocked`/`CreditLimitChanged`; `@Audited`); `ErrorCode.INVALID_CREDIT_LIMIT` (422); `PARTNER_WRITE` a `SALES_MANAGER`; `PartnerController` (`/api/v1/partners…`, `/api/v1/end-customers`, 8 operaciones); `identity.infra.PartnerActorAttributesResolver` (sustituye al resolver vacío; `actor.partnerId` por el contacto con el correo de la cuenta) y seed ampliado con el contacto `demo@portal.local` → `P-DEMO`; pruebas `CreditProfileTest` 4, `PartnerApiTest` 4, `PartnerPostgresTest` 2; `mvn -B -o verify` con PostgreSQL real (55432): **240 pruebas, 0 fallos, 0 errores, 0 omitidas**; `docs/api/openapi.json`: 38 operaciones; commit `7bc2c03` | 21,4 % | 23,7 % |
| 2026-12-26 | WF-06 (E2): proveedores, productos de proveedor y costos | +2 | +1 | `V4_1__suppliers.sql` (`supplier`, `supplier_product`, `supplier_purchase_order`; RLS `ENABLE + FORCE + tenant_isolation` en las tres; FK compuesta `(tenant_id, supplier_id)`; `CHECK` de costo, lead time, cantidad mínima y moneda); dominio `network`: `Supplier` (`register`, `deactivate`), `SupplierProduct`, `SupplierPurchaseOrder` (`create`, `place`), repositorios y adaptadores JPA; `SupplierCatalogService` (alta, productos con costo, baja con outbox `SupplierDeactivated`, `listPublic`, `listProducts`, `createPurchaseOrder` → `409 SUPPLIER_INACTIVE`), `@Audited` en los comandos; `ErrorCode.SUPPLIER_INACTIVE`; `SUPPLIER_READ`/`SUPPLIER_WRITE` en `PermissionCatalog`; `SupplierController` (`/api/v1/suppliers`, 6 operaciones) con `SupplierPublicView` sin `unitCost`/`supplierSku`/`leadTimeDays`; `SupplierApiTest` 4 (H2, incluido el contrato JSON de la vista del reseller) y `SupplierPostgresTest` 1 (RLS); `mvn -B -o verify` con PostgreSQL real (55432): **230 pruebas, 0 fallos, 0 errores, 0 omitidas**; `docs/api/openapi.json`: 30 operaciones; commit `154fbb4` | 19,8 % | 22,0 % |
| 2026-12-26 | WF-05 (E2): fabricantes, programas, autorizaciones y certificaciones | +3 | +1 | `V4__network_manufacturers_suppliers.sql` (parte 1: `manufacturer`, `manufacturer_program`, `manufacturer_authorization`, `certification`; RLS `ENABLE + FORCE + tenant_isolation` en las dos de negocio, único parcial de autorizaciones ACTIVE, FK compuesta al partner del mismo tenant); dominio `network`: `Manufacturer`, `ManufacturerProgram`, `ManufacturerAuthorization` (`grant`/`revoke`, `isEffectiveFor`), `Certification` (`isValidAt`), `AuthorizationPolicy` (`isAuthorized(partnerId, manufacturerId, territory, segment, onDate)` con `Clock` inyectado, `requireAuthorized` → `403 NOT_AUTHORIZED`, `isCertified`); `shared.config.ClockConfiguration`; `ManufacturerService` (registro con programas, concesión, revocación, certificación, consulta y check) con outbox `ManufacturerRegistered`/`AuthorizationGranted`/`AuthorizationRevoked` y `@Audited`; `ManufacturerController` (`/api/v1/manufacturers`, 6 operaciones) con `manufacturer:read`/`manufacturer:write` en `PermissionCatalog`; `scripts/seed-dev.sql` idempotente (tenant `PORTAL-DEMO` + `demo-portal` ADMIN, partner `P-DEMO`, `MFR-DEMO` con programa, autorización y certificación); pruebas `AuthorizationPolicyTest` 6, `ManufacturerApiTest` 4, `ManufacturerPostgresTest` 2; `mvn -B -o verify` con PostgreSQL real (55432): **225 pruebas, 0 fallos, 0 errores, 0 omitidas**; `docs/api/openapi.json`: 24 operaciones; commit `9288a61` | 18,8 % | 20,3 % |
| 2026-12-26 | FE-01 (portal): base del portal del reseller | +4 | +1 | `frontend/`: Next.js 16.5.3 (App Router) + React 19 + TS 5.9 + Tailwind 4; `/login` y `/` con `GET /api/v1/me`; placeholders `/catalog`, `/quotes`, `/orders`, `/invoices`, `/admin`; OIDC PKCE S256 con `state` + `code_verifier` en cookie httpOnly de 10 min y acceso local de demo (`NEXSYS_AUTH_MODE=local` → `POST /api/v1/auth/local-token`); cookie `nexsys_session` httpOnly/SameSite=Lax/Secure(prod); BFF-lite `api/bff/[...path]` que reenvía Bearer + `Idempotency-Key`/`If-Match`/`X-Correlation-Id`; tipos generados de `docs/api/openapi.json` (`npm run api:check`); `ProblemError`/`ProblemAlert` por `code` con `correlationId`; i18n es/en; nav por rol (ADMIN 5, SALES/SALES_MANAGER/RESELLER 4, FINANCE 3, VIEWER 3); `localStorage` prohibido por ESLint; CSP en `next.config.ts`; Vitest 34 pruebas (PKCE RFC 7636, sesión, OIDC, ProblemDetail, i18n, nav, `fetchApi` con MSW, `ProblemAlert` con Testing Library); `lint`, `typecheck` y `build` verdes; CI `.github/workflows/portal.yml`; smoke E2E local con backend real: login local → `/api/bff/me` 200 (`roles:["ADMIN"]` de la base) → `/` 200 con las 5 secciones; commit `c35db4e` | 17,2 % | 18,6 % |
| 2026-12-25 | WF-14 (E4): auditoría íntegra con cadena de hash — **cierra E4 y G2** | +2 | +1 | `V8_2__audit_chain.sql` (trigger `audit_chain_head_monotonic` que rechaza rebobinar, cambiar de tenant o borrar la cabeza; índice `(tenant_id, resource_type, resource_id, sequence DESC)`; función `tenants_with_audit_events()` `SECURITY DEFINER` para el job); `AuditHash` (`v1\|prev\|tenant\|occurred_at\|actor\|action\|resource_type\|resource_id\|before_hash\|after_hash\|correlation_id`, `occurred_at` truncado a microsegundos), `AuditChainHead`, `AuditChainService` (append en `REQUIRES_NEW` con `SELECT … FOR UPDATE` sobre la cabeza y reintento único si dos transacciones crean la cabeza a la vez), `AuditChainVerifier`, `AuditQueryService`; `@Audited` + `AuditAspect` (`@Order(300)`, `@AfterReturning`) en `IdentityService` (invite/assignRole/revokeAccess), `ApiCredentialService` (issue/rotate/revoke) y `OrderService` (confirm/cancel), con `AuditPayload` en `UserResponse`/`OrderResponse`; `POST /api/v1/audit/verify` y `GET /api/v1/audit-events` (ADMIN + `audit:verify`/`audit:read`, page ≤ 200); job diario `audit-chain-verify` (03:45); pruebas: `AuditHashTest` 4, `AuditApiTest` 5 (H2), `AuditChainPostgresTest` 4 (20 append concurrentes sin huecos, triggers, UPDATE con trigger desactivado → `HASH_MISMATCH`, función de tenants); `mvn -B -o verify` con PostgreSQL real (55432): **213 pruebas, 0 fallos, 0 errores, 0 omitidas**; `docs/api/openapi.json`: 18 operaciones; commit `685e5c1` | 15,1 % | 16,9 % |
| 2026-12-25 | WF-13 (E4): autorización por política y por atributo | +3 | +1 | `V8_1__access_policy.sql` (`access_policy` + RLS `ENABLE + FORCE`; `audit_event.correlation_id` a `varchar(64)`); `PermissionCatalog` (22 permisos, matriz de 7 roles), `PolicyCondition`/`PolicyContext`/`PolicyEvaluator` (DENY gana; por defecto denegar), `AuthorizationService` (roles efectivos de `user_role`, no del claim; auditoría `AuthorizationDenied`/`CrossTenantAccess` en `REQUIRES_NEW`), `AccessPolicyService` (`POST/GET /api/v1/access-policies`), `@RequiresPolicy` + `AuthorizationAspect` (`@Order(200)` tras `@PreAuthorize`), `RateLimitFilter` (`@Order(-50)`) con `429 TOO_MANY_REQUESTS` y `Retry-After`; `AuthorizationApiTest` 7, `RateLimitApiTest` 1, `AuthorizationPostgresTest` 2, `TenantEndpointIsolationTest` 8 (parametrizada por endpoint), unitarias 40; `mvn -B -o verify` con PostgreSQL real (55432): **200 pruebas, 0 fallos, 0 errores, 0 omitidas**; `docs/api/openapi.json`: 16 operaciones; commit `5c3fc4f` | 14,1 % | 15,3 % |
| 2026-12-25 | WF-12 (E4): identidad, roles y credenciales de API | +3 | +1 | `V8__identity_access.sql` (`user_account`, `role`, `permission`, `role_permission`, `user_role`, `api_credential` + RLS en las seis); resource server OAuth2/JWT (`oidc`/`local`, claims `sub`/`tid`/`tv`/`roles`/`scope`), `TenantContextFilter` con verificación de `token_version`, `401 UNAUTHENTICATED` y `403 FORBIDDEN` en RFC 9457; `GET /api/v1/me`, usuarios (`invite`, `assignRole`, `revokeAccess`) y credenciales de API (emisión, rotación con gracia de 24 h, revocación) con BCrypt; eventos `UserInvited`/`RoleAssigned`/`AccessRevoked`; `IdentityApiTest` 10, `IdentityPostgresTest` 4, unitarias 13; pruebas HTTP previas migradas a JWT real; `mvn -B -o verify` con PostgreSQL real (55432): **142 pruebas, 0 fallos, 0 errores, 0 omitidas**; commit `728fa36` | 12,5 % | 13,6 % |
| 2026-12-25 | WF-30 (R2): outbox, relay, sweeper, replay e inbox | +4 | +1 | `V14_2__outbox_envelope.sql`; sobre con `aggregateVersion`/`correlationId`/`causationId`; `claim_outbox_events` ordenada por agregado; `OutboxRelayPostgresTest` (6 pruebas de integración: rollback sin evento, huérfano `PUBLISHING` + sweeper + doble entrega con un solo efecto, dos relays concurrentes en orden, 10 fallos → `FAILED` + bloqueo + replay con el mismo `eventId`, `eventVersion` futura → DLQ, sobre completo con `tenant_id`); `mvn -B -o verify` con PostgreSQL real (55432): **112 pruebas, 0 fallos, 0 errores, 0 omitidas**; commit `09648b8` | 10,9 % | 11,9 % |
| 2026-12-25 | Track FE adoptado (diseño; sin código nuevo) | +0 | +0 | `11_frontend_portal.md`; `06` §4.1 y §10; plan y tablero recalculados a 192 S / 59 paquetes / 10 gates | 8,9 % | 10,2 % |
| 2026-12-25 | Diseño y fix pack (sin código nuevo) | +0 | +0 | Auditoría de coherencia, fix pack, glosario, docs 07–10, revisión 02–05; commits `ceb6ba5`, `47fc010`, `3f0c29f`; `mvn verify` 106 verdes | 8,9 % | 10,2 % |
| 2026-12-24 | E1 + Corte A (WF-01…04, WF-26, WF-29) | 17 | 6 | `mvn verify` con PostgreSQL real: 106 pruebas, 0 fallos, 0 omitidas; commit `d89ed04` | 8,9 % | 10,2 % |
| — | Línea base (antes de E1) | 0 | 0 | `V1`, 17 pruebas unitarias | 0 % | 0 % |

---

## 6. Próximos bloques

| Orden | Bloque | Paquetes | S | Al cerrar |
|---|---|---|---|---|
| 1 | E5 + FE-02 (pricing y catálogo del portal) | WF-15…18, FE-02 | 19 | 73 S (38,0 %), 23 paquetes (39,0 %), gate G3 |
| 2 | E6 (inventario y disponibilidad) | WF-19…21 | 8 | 81 S (42,2 %), 26 paquetes (44,1 %) |
| 3 | E7 + FE-03/FE-04 (carrito, cotización y portal) | WF-22…24, WF-29, FE-03, FE-04 | 19 | 100 S (52,1 %), 31 paquetes (52,5 %), gate G4 |
| 4 | E8 restante (orden, crédito y consistencia) | WF-25, WF-27, WF-28 | 9 | 109 S (56,8 %), 34 paquetes (57,6 %), gate G4 |

---

## 7. Lista de verificación para actualizar este archivo

1. `mvn -B -o verify` con `NEXSYS_TEST_DB_URL` apuntando al PostgreSQL local (puerto 55432) y salida guardada.
2. Confirmar las pruebas de aceptación de la fila del WF en `06` (§5–§8) y el DoD de §3.2.
3. Cambiar `[ ]` → `[x]` en §4 y recalcular §2 y §3 con las fórmulas de §1.
4. Añadir la fila en §5 con fecha, sesiones, paquetes y evidencia (commit + salida de pruebas).
5. Actualizar `AI_CONTEXT.md` §3 (estado del código) y §7 (registro) y el diario del agente.
6. Regenerar la vista HTML: `python scripts\build_docs.py` (actualiza `docs/progreso_implementacion.html` y el resto de páginas).
7. Commit con mensaje `feat(<contexto>): WF-xx …` o `test(...)`/`docs(...)` según corresponda.
