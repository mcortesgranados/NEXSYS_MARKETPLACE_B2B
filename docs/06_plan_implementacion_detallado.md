# Módulo 6 — Plan de implementación detallado
## 4 macro-fases, 14 etapas, 51 paquetes de backend + 8 de frontend (portal) y 192 sesiones

> **Qué es este documento.** Las 4 fases de `00_plan_maestro.md` §6 y `03_analisis_y_arquitectura.md` §10 son macro-fases: ordenan el alcance, pero no dicen qué se escribe, en qué orden, con qué migración, con qué endpoint, con qué evento ni con qué prueba. Este documento las descompone en **14 etapas**, **51 paquetes de backend (WF-01…WF-51)**, **8 paquetes de frontend para el portal del reseller (FE-01…FE-08)** y **10 gates (G0…G9)**, cada uno con entregables concretos, pruebas y propiedad de robustez que protege. No reemplaza a los documentos 00–05: los aterriza. El frontend se desarrolla en `11_frontend_portal.md`.

**Estado honesto.** El código tiene `V1`–`V3`, `V4`, `V4_1`, `V5`, `V8`, `V8_1`, `V8_2`, `V14`, `V14_1`, `V14_2`, los agregados básicos de `tenancy`, `identity` (WF-12, WF-13), `ordering` (WF-26/WF-29), `network` (WF-05: `Manufacturer`, `ManufacturerProgram`, `ManufacturerAuthorization`, `Certification`, `AuthorizationPolicy`; WF-06: `Supplier`, `SupplierProduct`, `SupplierPurchaseOrder`, `SupplierCatalogService`; WF-07: `Partner` ampliado con `CreditProfile`, `PartnerContact`, `PartnerAddress`, `EndCustomer`, `PartnerService`), `shared`, `audit` (WF-14), `catalog`, `pricing` e `integration`; WF-01…04, WF-05, WF-06, WF-07, WF-12, WF-13, WF-14, WF-26, WF-29 y **WF-30 están cerrados** con **240 pruebas verdes** contra PostgreSQL real (`AI_CONTEXT.md` §3): 6 de integración del outbox, relay, sweeper, replay e inbox (R2 cerrada, 21 S), 4 de identidad, 2 de autorización, 4 de la cadena de auditoría y 2 de la red de fabricantes sobre PostgreSQL con RLS, más las pruebas HTTP que ahora usan JWT reales. **E4 y G2 están cerrados** (8 de 8 S), **FE-01 está cerrado** (26-dic: `frontend/` con Next.js 16 + TypeScript + Tailwind, OIDC PKCE con cookie `httpOnly`, BFF-lite, `/me`, navegación por rol, `ProblemDetail`, i18n es/en y CI; 34 pruebas Vitest verdes más `lint`, `typecheck` y `build`; las pantallas de negocio del portal FE-02…FE-06 son placeholders) y **E2 está en curso** (WF-05, WF-06 y WF-07 cerrados; falta WF-08, contratos). El broker Kafka por Testcontainers sigue pendiente del pipeline con Docker (06 §3.5): las pruebas de WF-30 sustituyen el broker y la DLQ por grabadores con el mismo contrato. Este plan parte de ese estado real: el primer paquete no construye dominio, construye el arnés que hace verificable todo lo demás.

**Revisión de coherencia 24-dic (segunda pasada).** Este plan se alineó con `02`, `03`, `04` y `05`: `Shipment` usa la máquina `SM-06` (`CREATED/PICKING/SHIPPED/IN_TRANSIT/DELIVERED`, alternos `FAILED/RETURNED/CANCELLED`) y los eventos `ShipmentDispatched`/`RmaRequested`/`RmaCompleted`; la aprobación de descuento es `DiscountRequest` (WF-17) y `quote_approval` es historial; `draft_quote` no persiste; el dominio admite anotaciones JPA en el agregado (WF-01); V3 añade `tenant_id` a `sku` y `price_list_item`; se crean `product.catalog_id`, `currency_config`, `credit_account`, `quote_transition`, `mapping_rule` y `tracking_event`/`proof_of_delivery`; los gates de IA y los SLO son los de `05` §7.5 y §9.1; el corte de §9 tiene aritmética explícita (Corte A 17 S / Corte B 21 S).

> **Fix pack de coherencia 24-dic-2026 (cuarta pasada, cierre de la auditoría de diseño).** (1) El orden de ejecución pasa a **E1 → E4 → E2 → E3 → E5…**: E4 (identidad, autorización y auditoría) se adelanta antes de E2 para que la red comercial nazca con JWT, `@Audited` y `403 NOT_AUTHORIZED`; las sesiones no cambian. (2) WF-05 entrega el seed mínimo `scripts/seed-dev.sql` y el DoR acepta fixtures del paquete (WF-48 solo empaqueta el seed en Docker). (3) `OrderPlaced` pasa a `submit` y se añade `OrderDraftCreated` al crear el `DRAFT`. (4) `PaymentReceived` es de Integration (ERP); WF-33 deja de listarlo como propio. (5) La transición `BACKORDER → ALLOCATED` la hace Ordering (WF-28), no `BackorderService`. (6) `price_rule` += `scope`/`scope_ref` y `price_list` += `partner_tier`/`is_public`. (7) `ETag`/`If-Match` entra con WF-23/WF-26. (8) `credit_account` += `UNIQUE (tenant_id, partner_id, currency)`. (9) `06` §11.3 añade `IDEMPOTENCY_IN_PROGRESS` (47 códigos). (10) El guion de §13 dice «dos rebanadas con demo y dos diseñadas».

**Esfuerzo.** La unidad es **S = una sesión de 2 horas de trabajo efectivo con pruebas incluidas**. No incluye descubrimiento con negocio, reuniones ni ensayos de entrevista. Es una estimación de orden de magnitud para planificar, no un compromiso de plazo.

---

## 1. Leyenda y por qué este plan y no las 4 fases solas

| Código | Significa | Dónde vive |
|---|---|---|
| F1–F4 | Macro-fases del producto | `00_plan_maestro.md` §6, `03` §10.2 |
| E1–E14 | Etapas: sub-fases del plan, cada una con un gate propio (E = etapa) | este documento |
| WF-01…WF-51 | Paquetes de trabajo de backend (*work packages*): la unidad real de ejecución | este documento |
| FE-01…FE-08 | Paquetes de frontend del portal del reseller (8 paquetes, 32 S, gate G9) | `11_frontend_portal.md`; aquí §4.1 |
| P-01…P-17 | Propiedades verificables de robustez | `05_robustez.md` §1 |
| G0…G9 | Gates: evidencia mínima para cerrar una etapa (G0…G8) o el portal (G9): 10 gates | este documento §4 |
| V1…V18 | Migraciones Flyway en orden global de ejecución (V = versión): V1 núcleo, V2 robustez transversal, V3 RLS; V4–V18 la secuencia planificada de E2–E12; `V14_1` es la migración del relay ya aplicada en el código | §3.3, §5–§8 |
| R1–R4 | Rebanadas de demo para el corte de entrevista | este documento §9 |
| S | Sesión de 2 h de trabajo efectivo con pruebas | — |

**Cómo leer las siglas.** En este documento `E` es etapa (no evento ni módulo), `G` es gate, `P` es propiedad de robustez, `V` es migración Flyway, `S` es sesión, `WF` es el prefijo de paquete de trabajo de backend (*work package*, no un estado ni un flujo) y `FE` el de paquete de frontend (portal del reseller). Los módulos del producto se nombran con su número (1–24) o como «módulo N».

**No confundir** los códigos M0–M8 de `00_plan_maestro.md` §4 (módulos de la preparación: negocio, núcleo, IA, DevOps, entrevista) con los **módulos numerados 1–24** de `02_modelo_dominio_completo.md` §3 (módulos del producto). Este plan usa «módulo» solo para los 24 del dominio; a los M0–M8 los llama por su nombre.

### 1.1 Recap del alcance por macro-fase

| Macro-fase | Etapas | Paquetes | Módulos del mapa | Sesiones |
|---|---|---|---|---|
| **F1 — Fundaciones comerciales** | E1–E4 | 14 (WF-01…WF-14) | 1, 2, 3, 4, 5, 8, 19, 23, 24 | 39 |
| **F2 — Motor transaccional** | E5–E8 | 16 (WF-15…WF-30) | 6, 7, 9, 10, 11, 12, 13, 14 | 51 |
| **F3 — Ingresos recurrentes y cumplimiento** | E9–E12 | 13 (WF-31…WF-43) | 15, 16, 17, 18, 20, 21, 22 | 43 |
| **F4 — Inteligencia y operación** | E13–E14 | 8 (WF-44…WF-51) | Copiloto, RAG, agentes; CI/CD, observabilidad, K8s | 27 |
| **FE — Portal del reseller (frontend)** | transversal (tras E4, E5, E7, E8, E9 y E14) | 8 (FE-01…FE-08) | UI sobre 1–15 (catálogo, precio, carrito, cotización, orden, factura) | 32 |
| **Total** | **14 etapas + track FE** | **59 (51 WF + 8 FE)** | **24 módulos + transversales + portal** | **192 (384 h)** |

### 1.2 Por qué se rompe en 14 etapas y no en 4

1. **Una etapa cierra con un gate ejecutable.** Si el gate no corre en CI o en local con un comando, no es etapa.
2. **Cada paquete toca un conjunto pequeño de tablas, clases y endpoints.** Un paquete que no cabe en 3–4 sesiones es una etapa disfrazada y se divide.
3. **Las dependencias son explícitas.** El orden no es «Fase 1, luego Fase 2»: es un grafo que dice, por ejemplo, que `SalesOrder` (WF-26) no puede empezar sin la reserva condicional (WF-20), y que la reserva condicional no tiene sentido sin `StockItem` (WF-19).
4. **El corte de entrevista es una selección del plan, no otro plan.** §9 elige 6–7 paquetes de este mismo árbol (Corte A/B); lo demás se declara diseñado y planificado.

---

## 2. Punto de partida verificado al inicio (24 de diciembre de 2026, antes de E1)

| Existe | No existe |
|---|---|
| `marketplace-core` Spring Boot 3.5.16, Java 17, Maven; paquete `com.nexsys.marketplace` | `archunit`, `testcontainers`, `jqwik`, `springdoc-openapi` en el `pom.xml` |
| `shared`: `Money` (escala 4, `HALF_UP`), `DomainException`, `ApiExceptionHandler` | Catálogo de errores con `code`, `correlationId`, `retryAfter` |
| `tenancy`: `Tenant` + `TenantService` + `TenantController` (`POST /api/v1/tenants`) | `TenantContext`, RLS, filtro de tenant |
| `catalog`: `Product`, `Sku`, `ProductRepository` | Atributos, categorías, bundles, publicación, búsqueda |
| `network`: `Partner`, `PartnerRepository` | Fabricantes, proveedores, contratos, crédito, end customers |
| `pricing`: `PriceList`, `PriceListItem`, `PriceListRepository` | `PriceCalculation`, reglas, descuentos, aprobaciones, moneda/impuesto |
| `V1__core_schema.sql`: `tenant`, `partner`, `product`, `sku`, `price_list`, `price_list_item`, `audit_event`, `outbox_event` | `idempotency_record`, `inbox_message`, locks del outbox, cadena de auditoría, RLS |
| 17 pruebas verdes (3 `ProductTest`, 3 `PartnerTest`, 3 `PriceListTest`, 4 `MoneyTest`, 3 `TenantTest`, 1 contexto) | Pruebas de integración contra PostgreSQL real; `@Version` en uso; outbox, inbox, idempotencia, jobs, compensaciones |
| `docs/00`–`06`, `index.html`, `03`/`04`/`05`/`06` en HTML, build `python scripts\build_docs.py` | Repos `ai-copilot/`, `erp-integration/`, `infra/`; commits en git |

> **Foto histórica.** Esta tabla es el punto de partida antes de E1; el estado al cierre del 25-dic es el de §6.3/§9.2 y `AI_CONTEXT.md` §3 (112 pruebas, WF-01…04/26/29/30 cerrados).

**Consecuencia para el plan.** El primer paquete (WF-01) es arnés y arquitectura, no dominio. El segundo (WF-02) es contrato de error y OpenAPI. El tercero (WF-03) es el esquema transversal que `05_robustez.md` da por supuesto. Sin esos tres, cada paquete posterior inventa su propio estándar.

---

## 3. Reglas de ejecución

### 3.1 Definición de listo (DoR) para tomar un paquete

Un WF se puede empezar cuando: (1) sus dependencias están en `main` con el gate anterior en verde; (2) el paquete tiene escritos los nombres de tablas, clases, endpoints y eventos en este documento; (3) existe al menos una prueba definida en la fila del paquete; (4) hay datos de demo (tenant, partner, contrato, SKU) en los fixtures del paquete o en el seed mínimo `scripts/seed-dev.sql` que crece desde E2 (el seed completo y su empaquetado en Docker son de WF-48).

### 3.2 Definición de terminado (DoD) — aplica a todo paquete

1. **Dominio con invariantes**: el agregado no tiene setters públicos; las guardas viven en el agregado o en su servicio de dominio; `@Version` en la raíz.
2. **Migración Flyway** con `tenant_id`, `CHECK`, `UNIQUE` e índices; política RLS añadida en la misma migración.
3. **Endpoint** con `operationId`, códigos de respuesta y errores del catálogo; visible en `/v3/api-docs`.
4. **Eventos** por `OutboxWriter` en la misma transacción; nunca publicación directa.
5. **Pruebas**: unitarias de invariantes, de propiedad si hay dinero o prorrateo, integración contra PostgreSQL real si hay concurrencia, idempotencia, RLS u outbox.
6. **ArchUnit** en verde: dominio sin Spring MVC, Jackson ni servicios de aplicación (JPA permitido en el agregado); dependencias entre contextos solo por puertos públicos.
7. **Auditoría**: los comandos que cambian estado de negocio llevan `@Audited` y dejan `AuditEvent`.
8. **Documentación**: sección o fila en el documento del módulo y entrada en `AI_CONTEXT.md` §7.
9. **Demo reproducible**: una secuencia de `curl` o prueba de integración que se puede correr y mostrar.
10. **Sin deuda silenciosa**: lo que se posterga queda escrito como `TODO(WF-xx)` con el paquete que lo paga.

### 3.3 Reglas de migración (P-12)

- Cada migración es **expand**: añade tablas, columnas nullables o con default, índices `CONCURRENTLY` si la tabla ya está en producción. Los `NOT NULL` y los `DROP` van en una migración posterior cuando el código nuevo ya es el único desplegado.
- **Numeración global por orden de ejecución** (V2, V3, …); un documento no puede crear `V4` si otro ya creó `V5`. Este plan fija la secuencia (§5 a §8).
- Cada migración nueva **añade su política RLS** (`ENABLE` + `FORCE` + `tenant_isolation`) y sus claves compuestas `(tenant_id, ...)`. La migración `V3` aplica RLS a las tablas de `V1`; las siguientes lo hacen tabla por tabla. **Convención:** toda tabla de negocio lleva `tenant_id NOT NULL` (también las hijas, desnormalizado) y columnas `created_at`, `created_by`, `updated_at`, `updated_by`; las raíces llevan `version`. Únicas excepciones, de referencia global y lectura para tenants: `tenant`, `manufacturer`, `manufacturer_program`, `certification`, `currency_config`, `fx_rate` y `tax_rate` (`02` §6).
- **FK entre contextos:** solo hacia agregados de referencia estables (`tenant`, `partner`, `manufacturer`); nunca hacia agregados transaccionales mutables. Las demás referencias son por ID con validación en aplicación y reconciliación.
- La aplicación corre con un rol **sin** `BYPASSRLS`; migraciones y jobs administrativos usan un rol separado y auditado.

### 3.4 Regla de robustez por paquete

Ningún paquete se cierra sin declarar en su fila **qué propiedad P protege** y **qué prueba la demuestra**. Si un paquete no protege ninguna, está mal definido: es CRUD sin contrato. La matriz completa está en §11.2.

### 3.5 Niveles de prueba y cuándo corre cada uno

| Nivel | Qué cubre | Herramienta | Cuándo |
|---|---|---|---|
| Unitario | Invariantes, máquinas de estado, `Money` | JUnit 5 | cada `mvn test` |
| Propiedades | Redondeo, prorrateo, precedencia, permutación de reglas | jqwik | cada `mvn test` |
| Arquitectura | PKG-01 y PKG-02 | ArchUnit | cada `mvn test` |
| Integración | RLS, `SKIP LOCKED`, idempotencia, outbox, concurrencia de stock | Testcontainers PostgreSQL (+ Kafka) | cada `mvn verify` |
| Contrato | OpenAPI, stubs ERP/CRM/fabricante | springdoc + WireMock | cada `mvn verify` |
| Fallos | Relay caído tras publicar, 500 del fabricante, entrega doble | integración con fallos programados | cada `mvn verify` |
| IA | Golden set ≥ 60 casos | arnés en `ai-copilot/evals` | cada PR del copiloto |
| Carga | Camino cotizar → ordenar → confirmar | k6 (nocturno) | nightly |

**H2 no se usa** para RLS, outbox, `SKIP LOCKED`, idempotencia ni concurrencia: solo para pruebas de dominio sin base (se conserva donde ya existe) y se documenta la limitación.

### 3.6 Convenciones de código

- Paquetes por contexto: `com.nexsys.marketplace.<contexto>.{api,app,domain,infra}`; contextos: `tenancy`, `identity`, `network`, `catalog`, `pricing`, `inventory`, `sales`, `ordering`, `billing`, `subscriptions`, `logistics`, `integration`, `audit`, `shared`.
- El dominio es rico y no depende de Spring MVC ni de Jackson: el agregado lleva sus invariantes y puede llevar las anotaciones JPA de su mapeo (`@Entity`, `@Column`, `@Version`), como ya ocurre con `Product`, `Sku`, `Tenant`, `Partner`, `PriceList` y `PriceListItem`. Los repositorios son puertos en `domain` y sus adaptadores viven en `infra`; lo prohibido es un agregado anémico con setters públicos y lógica en el servicio.
- Dinero: `Money` (escala de la moneda, `HALF_UP`), nunca `double`; moneda obligatoria en toda operación con importe.
- Fechas: `Instant` en UTC en el dominio; zona horaria del contrato solo para prorrateo y vencimientos (se guarda `ZoneId` del contrato).
- IDs: UUID generados en la capa de aplicación (v4 en el código actual; v7 cuando se añada el generador), para que el agregado sea dueño de su identidad antes de persistir.
- Eventos: `record` inmutable, nombre en pasado, `eventVersion` entero, payload JSON con `tenantId`, `occurredAt`, `correlationId`, `causationId` y `aggregateVersion` (ADR-10; `05` §3.3). `aggregateVersion` se incrementa por agregado en cada evento de dominio.

### 3.7 Alcance negativo: lo que este plan NO hace

| No entra | Por qué | Dónde queda |
|---|---|---|
| Facturación electrónica DIAN | El marketplace no es el libro mayor; la factura fiscal la emite el ERP/proveedor certificado | `Invoice.externalRef`; integración ERP WF-41 |
| Comisiones y rebates | No tienen módulo propio en el mapa de 24; `00` §6 los menciona sin dueño de datos | Extensión de E12; fuera del plan base hasta confirmar el requisito |
| Reemplazo de Progress/OpenEdge | Es hipótesis de entrevista, no requisito confirmado | discovery (`03` §11) |
| Multi-región, activo-activo | Un solo despliegue y una sola región primaria bastan para 90 días | `03` §8.4 |
| App móvil / portal de autoservicio | Fuera del camino cotizar → ordenar → facturar | roadmap posterior |
| «Exactly once» en Kafka | No existe de forma honesta; se implementa idempotencia + deduplicación por inbox | `05` §12 |
| Migración de datos legados | No hay fuente conocida todavía | discovery |

### 3.8 Estimación por etapa (backend)

| Etapa | Sesiones | Etapa | Sesiones | Etapa | Sesiones |
|---|---|---|---|---|---|
| E1 | 10 | E6 | 8 | E11 | 5 |
| E2 | 12 | E7 | 11 | E12 | 14 |
| E3 | 9 | E8 | 17 | E13 | 15 |
| E4 | 8 | E9 | 9 | E14 | 12 |
| E5 | 15 | E10 | 15 | **Total backend** | **160** |

El track de frontend (FE-01…FE-08, §4.1) suma **32 S** más: **192 S y 59 paquetes** en total.

---

## 4. Mapa de etapas, gates y dependencias

| Etapa | Nombre | Módulos | Paquetes | S | Depende de | Gate |
|---|---|---|---|---|---|---|
| E1 | Plataforma y contrato técnico | 1, 23, 24 (habilitadores) | WF-01…04 | 10 | — | G0 |
| E2 | Red comercial | 2, 3, 8, 19 | WF-05…08 | 12 | E4 | G1 |
| E3 | Catálogo y publicación | 4, 5 | WF-09…11 | 9 | E2 | G1 |
| E4 | Identidad, autorización y auditoría | 23, 24, 1 | WF-12…14 | 8 | E1 | G2 |
| E5 | Pricing Engine y descuentos | 6, 7 | WF-15…18 | 15 | E2, E3, E4 | G3 |
| E6 | Inventario y disponibilidad | 9, 10 | WF-19…21 | 8 | E3 | G3 |
| E7 | Carrito, cotización versionada e idempotencia HTTP | 11, 12 | WF-22…24, WF-29 | 11 | E5, E6 | G4 |
| E8 | Orden, crédito y consistencia transaccional | 13, 14 | WF-25…28, WF-30 | 17 | E6, E7 | G4 |
| E9 | Facturación | 15 | WF-31…33 | 9 | E8 | G5 |
| E10 | Suscripciones y renovaciones | 16, 17 | WF-34…37 | 15 | E8, E9 | G5 |
| E11 | Logística y fulfillment | 18 | WF-38…39 | 5 | E8, E9 | G6 |
| E12 | Integraciones ERP, CRM y fabricantes | 20, 21, 22 | WF-40…43 | 14 | E8, E10, E11 | G6 |
| E13 | Copiloto de ventas con IA | Transversal | WF-44…47 | 15 | E3, E5, E6, E8 | G7 |
| E14 | Operación, CI/CD y continuidad | Transversal | WF-48…51 | 12 | Todo | G8 |

**Los gates y su evidencia:**

| Gate | Se cierra cuando… | Evidencia ejecutable |
|---|---|---|
| G0 | Hay arnés, contrato de error y RLS | `mvn verify` con ArchUnit + Testcontainers; test A/B de tenant en 404 |
| G1 | Red comercial y catálogo publicados | búsqueda «16 GB / 512 GB» devuelve solo SKU autorizados del partner |
| G2 | Identidad, permisos y auditoría | matriz rol × acción; cadena de hash verificada y rota si se altera una fila |
| G3 | Precio explicable y stock que no se sobrevende | replay de `PriceCalculation` idéntico; dos hilos por el último ATP → uno gana |
| G4 | Cotizar → aceptar → ordenar → confirmar con outbox | doble `POST` → una orden; rollback no deja evento; relay caído republica sin doble efecto |
| G5 | Factura y suscripción con prorrateo | `sum(line.total) = invoice.total`; cambio de asientos prorratea a 365; `PROVISIONING_FAILED` no factura |
| G6 | Logística e integraciones toleran fallos | ERP caído → orden local confirmada y una sola entrega al volver; DLQ con replay |
| G7 | Copiloto con tools, citas y HITL | 0 precios inventados en golden set; borrador no persiste sin confirmación |
| G8 | Stack reproducible y operable | `docker compose up` + smoke; restauración PITR medida; alertas de SLO probadas |
| G9 | Portal del reseller operable de punta a punta | Playwright: login → catálogo → precio → carrito → cotización → aprobación de descuento → orden → factura; axe sin violaciones críticas; doble clic en «Crear orden» → una sola orden; token ausente de `localStorage` |

**Camino crítico:** E1 → E4 → E2 → E3 → E5 → E7 → E8 → E9 → E10 → E12 → E14. E4 (identidad, autorización y auditoría) va antes de E2 para que la red comercial nazca con JWT, `@Audited` y `403 NOT_AUTHORIZED`; E6 (inventario) se puede ejecutar en paralelo con E3/E5 si hay dos personas; E11 y E13 tienen holgura.

### 4.1 Track de frontend — Portal del reseller

El marketplace se usa desde un portal, no desde Swagger. El frontend es un track con 8 paquetes (FE-01…FE-08), 32 sesiones y gate propio (G9); su diseño completo está en `11_frontend_portal.md`. Con una sola persona se intercala después de la etapa que le da API; no cambia el orden del backend.

| Paquete | Entrega | Depende de | S |
|---|---|---|---|
| FE-01 | Base del portal: Next.js + TS, OIDC PKCE, BFF-lite con cookie `httpOnly`, `/me`, navegación por rol, `ProblemDetail`, CI | E4 | 4 | **Hecho (26-dic)**: `frontend/`, 34 pruebas Vitest, `lint`/`typecheck`/`build` verdes; ver `11_frontend_portal.md` §6 |
| FE-02 | Catálogo y ficha de SKU: búsqueda, filtros, precio con desglose, disponibilidad con `observedAt` | E3, E5 | 4 |
| FE-03 | Precio explicable y carrito: desglose de 7 pasos, vigencia, moneda, recálculo, expiración | E7 | 4 |
| FE-04 | Cotizaciones versionadas y descuentos: versiones, enviar/aceptar/rechazar/cancelar con `If-Match`, solicitud y aprobación | E7, E5, E4 | 4 |
| FE-05 | Orden: crear con `Idempotency-Key`, confirmar, cancelar, línea de tiempo, diálogos `409`/`412`/`422` | E8 | 4 |
| FE-06 | Facturación: lista y detalle, impuestos, totales, notas crédito | E9 | 4 |
| FE-07 | E2E (Playwright), accesibilidad (axe), contrato OpenAPI/MWS, matriz rol × acción | FE-01…FE-06 | 4 |
| FE-08 | Operación del portal: contenedor en compose, web-vitals, `correlationId`, runbooks y guía de demo | FE-07, E14 | 4 |

**Total:** 59 paquetes (51 WF + 8 FE), **192 sesiones** (160 + 32) y 10 gates (G0–G9). El impacto en el calendario y en la holgura está en §10.

---

## 5. Macro-fase 1 — Fundaciones comerciales

### 5.1 Etapa E1 — Plataforma y contrato técnico

**Módulos:** 1 (multi-tenancy), 23 (seguridad, como habilitador), 24 (auditoría, como esquema). **Propiedades:** P-07, P-12, P-16. **Depende de:** nada. **Sesiones:** 10. **Gate:** G0.

| ID | Paquete y entregables concretos | Pruebas y criterio de aceptación | S |
|---|---|---|---|
| WF-01 | **Arnés de calidad y arquitectura.** `pom.xml`: `archunit-junit5`, `testcontainers` (postgresql, kafka), `jqwik`, `springdoc-openapi-starter-webmvc-ui`, `pitest`. `AbstractPostgresTest` con `@ServiceConnection` y migraciones aplicadas (`application-test.yml`); `application-h2.yml` para las pruebas de API sin Docker y `@Testcontainers(disabledWithoutDocker = true)` para que `mvn verify` siga verde donde no hay daemon. Reglas ArchUnit: `LayerArchitectureTest` (PKG-01: `api → app → domain`, `infra → domain`, `api` no toca `infra`), `ContextBoundaryTest` (PKG-02: un contexto solo importa `api`/puertos públicos de otro), `DomainPurityTest` (sin Spring MVC, Jackson ni servicios de aplicación en `*.domain`; `@Entity`/`@Column` permitidos en el agregado). Script `scripts\verify.ps1`. | Una dependencia cruzada introducida a propósito rompe el build; Testcontainers levanta PostgreSQL 16 y aplica `V1` desde cero; `mvn verify` verde en máquina limpia. | 3 |
| WF-02 | **Contrato de API y errores.** `ErrorCode` (enum con `code`, `httpStatus`, `retryAfter`, `title`): `VALIDATION_FAILED`, `FORBIDDEN`, `NOT_FOUND`, `CONFLICT`, `ILLEGAL_STATE_TRANSITION`, `CONCURRENT_MODIFICATION`, `INSUFFICIENT_ATP`, `CREDIT_LIMIT_EXCEEDED`, `IDEMPOTENCY_IN_PROGRESS`, `IDEMPOTENCY_KEY_REUSED`, `IDEMPOTENCY_KEY_REQUIRED`, `QUOTE_EXPIRED`, `DISCOUNT_ABOVE_MAX`, `TENANT_SUSPENDED`, `PRECONDITION_FAILED`, `INTERNAL_ERROR`, más `METHOD_NOT_ALLOWED` (405) y `UNSUPPORTED_MEDIA_TYPE` (415) que el handler necesita para cubrir el contrato HTTP. El catálogo canónico —código, HTTP, paquete dueño y condición— está en §11.3; `ErrorCode` es la semilla y la lista es **abierta**: cada paquete que introduzca una condición nueva añade su código con `httpStatus`, título y prueba; ningún código se duplica con otro nombre (el catálogo `ErrorCode` es el único). `ApiExceptionHandler` RFC 9457 con `code`, `correlationId`, `errors[]`, `retryAfter`; **reemplaza** al handler actual, que traduce todo `DomainException` a 422, y actualiza las pruebas que fijaban ese comportamiento. `CorrelationIdFilter` (MDC + cabecera `X-Correlation-Id`). `PageResponse<T>` uniforme. `OpenApiContractTest`: todo endpoint con `operationId`, `tags`, respuestas 2xx/4xx/5xx documentadas; `docs/api/openapi.json` exportado en cada build. | Cada `ErrorCode` tiene exactamente un `httpStatus` y un mapeo desde una excepción; MockMvc de un 409 devuelve `application/problem+json` con `code`, `correlationId` y `retryAfter`; el `openapi.json` generado contiene `/api/v1/tenants`. | 2 |
| WF-03 | **Esquema transversal de robustez (`V2__robustez_transversal.sql`).** `idempotency_record` (PK `(tenant_id, key)`, `operation`, `request_hash`, `status`, `response_status`, `response_body jsonb`, `created_at`, `expires_at`, índice por `expires_at`); `inbox_message` (PK `(consumer, message_id)`, `tenant_id`, `processed_at`, `status`, `error varchar(2000)`); `outbox_event` += `tenant_id`, `event_version`, `next_attempt_at`, `last_error`, `locked_until`, `created_at` e índice `(status, next_attempt_at, created_at)`; `audit_event` += `sequence`, `hash`, `previous_hash`, `UNIQUE (tenant_id, sequence)`; `audit_chain_head` (una fila por tenant con `last_sequence`, `last_hash`, bloqueo `FOR UPDATE`). Entidades y repositorios: `OutboxEvent` + `OutboxWriter.append(...)` (sin relay), `InboxMessage`, `IdempotencyRecord`, `AuditEvent`. Función SQL `app_tenant_id()`. | Migración aplicada sobre una base con `V1` y datos; PK compuesta de idempotencia rechaza duplicado; `OutboxWriter.append` no llama a Kafka; `sequence` por tenant no admite duplicados; prueba de que `outbox_event` acepta `tenant_id NULL` solo en eventos de plataforma. | 2 |
| WF-04 | **Tenancy, RLS y ciclo de vida (`V3__row_level_security.sql`).** `TenantContextHolder` con ámbito `AutoCloseable` sobre `ThreadLocal` (`ScopedValue` es Java 21+; el contrato es el mismo); `TenantAwareJpaTransactionManager` ejecuta `select set_config('app.tenant_id', :tid, true)` al abrir la transacción y `TenantContextBinder` lo re-fija dentro de una transacción ya abierta (alta de tenant); el filtro `tenant_id` en repositorios lo aporta RLS y, en la capa de aplicación, el ámbito del `TenantContextHolder`; RLS `ENABLE` + `FORCE` + política `tenant_isolation` en `tenant`, `partner`, `product`, `sku`, `price_list`, `price_list_item`, `audit_event`, `outbox_event`, `idempotency_record`, `inbox_message` (en `tenant`: `id = current_setting('app.tenant_id')::uuid`). La misma migración añade `tenant_id` a `sku` y `price_list_item` (nullable → backfill desde `product`/`price_list` → `NOT NULL`, con FK compuesta `(tenant_id, id)`) y `parent_id` a `tenant`; sin esa columna la política no puede aplicarse a las tablas hijas. `TenantService` con `create`, `get`, `suspend`, `reactivate` (`create → ACTIVE → SUSPENDED → CLOSED`), eventos `TenantProvisioned` y `TenantSuspended` en el outbox dentro de la misma transacción. Los endpoints `POST /{id}/suspend` y `POST /{id}/reactivate`, el listado de plataforma y el `409 TENANT_SUSPENDED` en escrituras se cierran en WF-12: necesitan el `tid` del JWT y el rol `platform-admin` (hoy `TenantController` expone `POST /api/v1/tenants` y `GET /{id}`). | Sin `app.tenant_id`, `SELECT` sobre tablas comerciales devuelve 0 filas; tenant B pide un id de A → `404` y no hay efecto; la prueba corre con el rol de aplicación (sin `BYPASSRLS`) y un superusuario queda detectado como advertencia; el `409 TENANT_SUSPENDED` en escrituras queda para WF-12. | 3 |

**DoD de E1.** `mvn verify` verde con ArchUnit y Testcontainers; RLS activa en las ocho tablas de `V1`; catálogo de errores con al menos 12 códigos usados por tests; `openapi.json` exportado.

> **Estado de E1 al 24-dic (implementación).** WF-01…WF-04 implementados. Sin Docker, `mvn verify` da 56 pruebas con 7 omitidas (las de PostgreSQL); contra PostgreSQL real (16 por Testcontainers o 18 local con `NEXSYS_TEST_DB_URL`) da 56 verdes, 0 omitidas. La aplicación corre con el rol `marketplace_app` (sin `SUPERUSER` ni `BYPASSRLS`) y Flyway con el administrador. Decisiones de implementación: `TenantContextHolder` sobre `ThreadLocal` (Java 17), `TenantAwareJpaTransactionManager` en lugar de un interceptor AOP, `GET /api/v1/tenants` (listado) retirado porque RLS lo impide sin rol de plataforma — vuelve en WF-12 junto con `suspend`/`reactivate` por HTTP y el `409 TENANT_SUSPENDED` en escrituras.
**Demo.** Tenant A crea un partner; tenant B intenta leerlo y recibe `404`; el intento queda en log con `correlationId`; `mvn test` demuestra que una regla ArchUnit rompe el build.
**Riesgo.** Querer meter Spring Security completo aquí: el filtro de tenant se prueba con un `TenantContext` inyectado en tests y se conecta al JWT en WF-12.

---

### 5.2 Etapa E2 — Red comercial

**Módulos:** 2 (fabricantes), 3 (proveedores), 19 (clientes), 8 (contratos). **Propiedades:** P-04, P-07, P-08. **Depende de:** E4. **Sesiones:** 12. **Gate:** G1.

| ID | Paquete y entregables concretos | Pruebas y criterio de aceptación | S |
|---|---|---|---|
| WF-05 | **Fabricantes, programas y autorizaciones (`V4__network_manufacturers_suppliers.sql`, parte 1).** Tablas `manufacturer`, `manufacturer_program`, `manufacturer_authorization` (`partner_id`, `authorization_type`, `territory`, `segment`, `status`, `valid_from`, `valid_to`), `certification`. Agregado `Manufacturer`; `AuthorizationPolicy.isAuthorized(partnerId, manufacturerId, territory, segment, onDate)`; comandos `registerManufacturer`, `grantAuthorization`, `revokeAuthorization`, `registerCertification`; consulta `GET /api/v1/manufacturers/{id}/authorizations?partnerId=`; eventos `ManufacturerRegistered`, `AuthorizationGranted`, `AuthorizationRevoked`; `@Audited` en los tres comandos; seed mínimo `scripts/seed-dev.sql` (tenant demo, partner, contrato, SKU) que crece por etapa y que WF-48 empaqueta en Docker. | Autorización con `validTo` anterior a la fecha → `403 NOT_AUTHORIZED`; territorio distinto → denegado; revocada en la misma transacción → el siguiente `isAuthorized` es falso; `AuthorizationPolicyTest` con reloj fijo (`Clock` inyectado); certificación vencida no habilita venta que la exige. | 3 |
| WF-06 | **Proveedores, productos de proveedor y costos (`V4`, parte 2).** Tablas `supplier`, `supplier_product` (`supplier_sku`, `unit_cost`, `currency`, `lead_time_days`, `minimum_quantity`, `status`), `supplier_purchase_order`. Agregado `Supplier`; `SupplierProduct` como entidad; `SupplierCatalogService`; `SupplierDeactivated` evento; `GET /api/v1/suppliers`, `POST /api/v1/suppliers/{id}/products`. La vista que consume el reseller es una proyección distinta (`SupplierPublicView`) sin `unitCost`. | Un test de contrato JSON confirma que ninguna respuesta del reseller contiene `unitCost`, `supplierSku` ni `leadTimeDays`; proveedor `INACTIVE` → `POST` de orden a proveedor devuelve `409 SUPPLIER_INACTIVE`; `unitCost` con moneda distinta exige que exista tasa registrada (se completa en WF-18, se marca `TODO(WF-18)`). | 2 |
| WF-07 | **Partners, clientes finales y crédito (`V5__network_partners.sql`).** Amplía `partner` (`parent_id`, `territory`, `segment`, `credit_limit`, `credit_currency`, `payment_terms`, `risk_status`, `version`), crea `partner_contact`, `partner_address` (`FISCAL`, `SHIPPING`), `end_customer` (`reseller_id` FK a partner). Agregado `Partner` con `CreditProfile` (límite, moneda, plazo, riesgo) y métodos `canOrder(amount, currency)`; `EndCustomer` con invariante «pertenece a un reseller»; eventos `PartnerRegistered`, `PartnerBlocked`, `CreditLimitChanged`; API `/api/v1/partners`, `/partners/{id}/contacts`, `/partners/{id}/addresses`, `/end-customers`. | Partner de tenant A no lista end customers de B (`404`); `creditLimit < 0` → `422`; `riskStatus = BLOCKED` hace `canOrder` falso; borrar contacto fiscal no altera una orden ya emitida (test con orden congelada en WF-26); dirección fiscal inmutable hacia atrás. | 3 |
| WF-08 | **Contratos, reglas y compromisos (`V6__network_contracts.sql`).** Tablas `contract` (`type`: FRAMEWORK, PROMOTION, ENTERPRISE, GOVERNMENT; `status`, `currency`, `valid_from`, `valid_to`, `payment_terms`, `credit_limit`, `auto_renew`, `version`), `contract_rule` (`rule_type`: DISCOUNT, PRICE_LIST, PAYMENT_TERM, COMMITMENT, TERRITORY; `scope`, `value_json`, `priority`, `stackable`), `contract_commitment` (`period_start`, `period_end`, `minimum_quantity`, `minimum_amount`, `consumed_quantity`, `consumed_amount`, `status`). Agregado `Contract` con transiciones `DRAFT → ACTIVE → SUSPENDED → EXPIRED/TERMINATED`; `ContractEvaluator.applicableRules(partnerId, manufacturerId, skuId, onDate)` ordenado por prioridad y especificidad; `ContractCommitment.consume(...)`; eventos `ContractSigned`, `ContractActivated`, `ContractExpired`; API `/api/v1/contracts`, `/contracts/{id}/rules`, `/contracts/{id}/commitments`. | Contrato vencido no devuelve reglas (`onDate` posterior a `validTo`); orden determinista de reglas con empate de prioridad (especificidad SKU > producto > categoría > fabricante); compromiso acumula y no decrece; transición `EXPIRED → ACTIVE` → `409 ILLEGAL_STATE_TRANSITION`; moneda del contrato distinta a la de la cotización exige regla de conversión (se valida en WF-18). | 4 |

> **WF-05 cerrado (26-dic): fabricantes, programas, autorizaciones y certificaciones.** `V4__network_manufacturers_suppliers.sql` (parte 1): `manufacturer` (code único global, país ISO, `ACTIVE`/`INACTIVE`), `manufacturer_program` (tier y vigencia, único por fabricante+código), `manufacturer_authorization` (tenant, FK compuesta al partner del mismo tenant, tipo `RESELLER`/`DISTRIBUTOR`/`SERVICE_PROVIDER`, territorio y segmento con `*` comodín, vigencia, revocación con actor/fecha/motivo, único parcial de ACTIVE idénticas) y `certification` (código por partner+fabricante, vigencia, `ACTIVE`/`REVOKED`), con RLS `ENABLE + FORCE + tenant_isolation` en las dos tablas de negocio. Dominio `network`: `Manufacturer` (agregado), `ManufacturerProgram`, `ManufacturerAuthorization` (`grant`, `revoke` — revocar dos veces es `409 ILLEGAL_STATE_TRANSITION`, `isEffectiveFor(onDate, territorio, segmento)`), `Certification` (`isValidAt`), `AuthorizationPolicy` (`isAuthorized(partnerId, manufacturerId, territory, segment, onDate)` con `Clock` inyectado, `requireAuthorized` → `403 NOT_AUTHORIZED`, `isCertified`/`requireCertified`; una certificación vencida no habilita). `shared.config.ClockConfiguration` provee el `Clock` del sistema. Aplicación: `ManufacturerService` (`register` con programas, `grant`, `revoke`, `registerCertification`, `listAuthorizations`, `checkAuthorization`), con eventos `ManufacturerRegistered`, `AuthorizationGranted` y `AuthorizationRevoked` en el outbox y `@Audited` en los tres comandos (`ManufacturerRegistered`, `AuthorizationGranted`, `AuthorizationRevoked`, `CertificationRegistered`). API `ManufacturerController` en `/api/v1/manufacturers` (6 operaciones, `manufacturer:write` y `manufacturer:read` en `PermissionCatalog`: `ADMIN` y `SALES_MANAGER` escriben; `SALES`, `SALES_MANAGER`, `RESELLER` y `ADMIN` leen). Seed `scripts/seed-dev.sql` idempotente: tenant `PORTAL-DEMO` + usuario `demo-portal` con ADMIN, partner `P-DEMO`, fabricante `MFR-DEMO` con programa, autorización y certificación; los TODO de contrato (WF-08) y SKU (WF-10) quedan anotados. Pruebas: `AuthorizationPolicyTest` 6 (reloj fijo: vigencia, `validTo` anterior → `403 NOT_AUTHORIZED`, otro territorio, revocación inmediata, comodín, certificación vencida), `ManufacturerApiTest` 4 (H2: registro con outbox y auditoría, duplicado `409`, RBAC, concesión/revocación/consulta con `403 NOT_AUTHORIZED` por territorio y por fecha, partner de otro tenant `404`, certificación), `ManufacturerPostgresTest` 2 (RLS de las dos tablas, escritura cruzada rechazada, revocación en la misma transacción deja de autorizar); `mvn -B -o verify` con PostgreSQL real: **225 pruebas, 0 fallos, 0 omitidas**. Límites: la parte 2 de `V4` (proveedores, WF-06) entra en `V4_1`; `manufacturer` y `manufacturer_program` son referencias globales sin RLS (lectura para los tenants, escritura restringida en la aplicación a `ADMIN`/`SALES_MANAGER`); el comodín `*` no está aislado por territorio; no hay endpoint de baja de fabricante ni de programa (`Program` solo se crea en el alta); `AuthorizationPolicy` evalúa por suscripción exacta de partner+fabricante (`findByPartnerAndManufacturer`), no por partner padre.

> **WF-06 cerrado (26-dic): proveedores, productos de proveedor y costos.** `V4_1__suppliers.sql` (parte 2 de `V4`, que ya estaba aplicada): `supplier` (por tenant, `code` único por tenant, tipo `MANUFACTURER`/`DISTRIBUTOR`/`LOGISTICS`/`SERVICE`, país ISO, `tax_id`, `ACTIVE`/`INACTIVE` con `deactivated_at`), `supplier_product` (`supplier_sku`, `name`, `unit_cost` numeric(19,4) ≥ 0, `currency` ISO-3, `lead_time_days` ≥ 0, `minimum_quantity` > 0, `sku_id` nullable con `TODO(WF-10)` hasta que E3 cree el catálogo, único por proveedor+SKU) y `supplier_purchase_order` (`order_id`, `status` `DRAFT`/`PLACED`/`CANCELLED`, `currency`, `total`, `requested_date`, `external_ref`), con RLS `ENABLE + FORCE + tenant_isolation` en las tres y FK compuesta `(tenant_id, supplier_id)` → `supplier (tenant_id, id)`. Dominio `network`: `Supplier` (`register`, `deactivate` — dos veces → `409 ILLEGAL_STATE_TRANSITION`), `SupplierProduct`, `SupplierPurchaseOrder` (`create` en `DRAFT`, `place`), repositorios. Aplicación: `SupplierCatalogService` (`register`, `addProduct`, `deactivate` con evento `SupplierDeactivated` en el outbox, `listPublic`, `listProducts`, `createPurchaseOrder` con `409 SUPPLIER_INACTIVE` si el proveedor está inactivo), `@Audited` en los comandos (`SupplierRegistered`, `SupplierProductAdded`, `SupplierDeactivated`, `SupplierPurchaseOrderCreated`); `ErrorCode.SUPPLIER_INACTIVE` (409); `PermissionCatalog` añade `SUPPLIER_READ` (ADMIN, SALES_MANAGER, SALES, RESELLER) y `SUPPLIER_WRITE` (ADMIN, SALES_MANAGER). API `SupplierController` en `/api/v1/suppliers` (6 operaciones): `POST /`, `GET /` con `SupplierPublicView` (id, code, legalName, status, country y productos con `name`/`status`, **sin** `unitCost`, `supplierSku` ni `leadTimeDays`), `GET /{id}/products` y `POST /{id}/products` (vista interna con costo, solo `ADMIN`/`SALES_MANAGER`), `POST /{id}/deactivate` y `POST /{id}/purchase-orders`. Pruebas: `SupplierApiTest` 4 (H2: registro y producto con auditoría, contrato JSON de la vista del reseller sin `unitCost`/`supplierSku`/`leadTimeDays`, `409 SUPPLIER_INACTIVE` en orden a proveedor y en alta de producto, doble baja `409`, `404` entre tenants), `SupplierPostgresTest` 1 (RLS de las tres tablas y escritura cruzada rechazada); `mvn -B -o verify` con PostgreSQL real: **230 pruebas, 0 fallos, 0 omitidas**; `docs/api/openapi.json`: 30 operaciones. Límites: `TODO(WF-18)` el `unitCost` en moneda distinta a la del tenant se guarda tal cual y la tasa de cambio registrada llega con el motor de moneda; `TODO(WF-10)` `sku_id` nullable y sin FK; no hay endpoint para enviar/`place` la orden a proveedor (`place` está en el dominio); `supplier.code` se valida en el dominio pero la base solo lo acota por tamaño; la orden a proveedor no encadena todavía con `order_fulfillment` (E8/WF-28).

> **WF-07 cerrado (26-dic): partners, clientes finales y crédito.** `V5__network_partners.sql`: amplía `partner` con `parent_id` (FK `(tenant_id, parent_id)` → `partner`, `parent_id <> id`), `territory`, `segment`, `payment_terms` (≥ 0) y `risk_status` (`NORMAL`/`WATCH`/`BLOCKED`); crea `partner_contact` (nombre, correo único en el partner, teléfono, rol), `partner_address` (`FISCAL`/`SHIPPING`, inmutable: sin `UPDATE` ni `DELETE`) y `end_customer` (`reseller_id` con FK compuesta al partner, único `(tenant_id, reseller_id, tax_id)`), con RLS `ENABLE + FORCE + tenant_isolation` en las tres. Dominio `network`: `Partner` ampliado (`CreditProfile` con límite, moneda, plazo y riesgo; `canOrder(amount, currency)` falso si `status` o `riskStatus` es `BLOCKED`, si la moneda no es la del crédito o si el monto supera el límite; `changeCreditLimit` con `422 INVALID_CREDIT_LIMIT` si es negativo; `block()` pone también `riskStatus` en `BLOCKED`), `PartnerContact`, `PartnerAddress` (sin mutadores), `EndCustomer` (siempre colgado de un reseller), repositorios y adaptadores JPA por tenant. Aplicación: `PartnerService` (`register`, `addContact`, `removeContact`, `addAddress`, `block`, `changeCreditLimit`, `registerEndCustomer` — el reseller debe ser `RESELLER` del tenant, si no `400`; `listEndCustomers` con `404` si el reseller no es del tenant), eventos `PartnerRegistered`, `PartnerBlocked` y `CreditLimitChanged` en el outbox, `@Audited` en los comandos; `ErrorCode.INVALID_CREDIT_LIMIT` (422); `PARTNER_WRITE` añadido a `SALES_MANAGER`. API `PartnerController`: `POST /api/v1/partners`, `POST /{id}/contacts`, `DELETE /{id}/contacts/{contactId}`, `POST /{id}/addresses`, `POST /{id}/block`, `PATCH /{id}/credit`, `POST /api/v1/end-customers`, `GET /api/v1/end-customers?resellerId=` (8 operaciones). `ActorAttributesResolver` real: `identity.infra.PartnerActorAttributesResolver` sustituye al resolver vacío y devuelve `actor.partnerId` buscando el `partner_contact` cuyo correo coincide con la cuenta del usuario (SQL en `identity.infra` para no violar PKG-02); el seed añade el contacto `demo@portal.local` → `P-DEMO`. Pruebas: `CreditProfileTest` 4 (límite/moneda/riesgo `BLOCKED`, `422 INVALID_CREDIT_LIMIT`, inmutabilidad de `PartnerAddress`), `PartnerApiTest` 4 (H2: registro con outbox y auditoría, duplicado `409`, `422`, bloqueo con `canOrder` falso, contacto/dirección, borrar contacto no altera la orden emitida, cliente final solo de un reseller y `404` entre tenants), `PartnerPostgresTest` 2 (RLS de las tres tablas, escritura cruzada rechazada, resolver real con el contacto por correo) → `mvn -B -o verify` con PostgreSQL real: **240 pruebas, 0 fallos, 0 omitidas**; `docs/api/openapi.json`: 38 operaciones. Límites: `canOrder` compara contra el límite pero no consume el libro `CreditAccount` (WF-27); `parentId` se valida como partner del tenant pero `AuthorizationPolicy` aún no hereda autorizaciones del padre; no hay endpoint de `GET /partners/{id}` ni de listado de contactos/direcciones (solo alta y baja de contacto); `trade_name` del modelo 02 no se añadió; la inmutabilidad de la dirección es de dominio y de API (la base no tiene trigger que impida `UPDATE`); el resolver usa el correo como vínculo (un cambio de correo rompe el vínculo hasta actualizar el contacto).

**DoD de E2.** Un reseller autorizado existe con contrato vigente y reglas aplicables; el costo del proveedor es invisible para el reseller; autorización y vigencia se prueban con reloj fijo.
**Demo.** Alta de fabricante → autorización a partner en territorio CO, segmento CORPORATIVO → contrato marco con regla `DISCOUNT 8%` → `GET /contracts/{id}/rules?skuId=` devuelve la regla aplicable; el mismo contrato con fecha posterior al `validTo` devuelve vacío.
**Riesgo.** Modelar el contrato como bolsa de reglas genéricas (`value_json` sin esquema). Mitigación: `value_json` validado con JSON Schema por `rule_type` en WF-08.

---

### 5.3 Etapa E3 — Catálogo y publicación

**Módulos:** 4 (catálogo centralizado), 5 (productos y SKU). **Propiedades:** P-04, P-07, P-08. **Depende de:** E2. **Sesiones:** 9. **Gate:** G1.

| ID | Paquete y entregables concretos | Pruebas y criterio de aceptación | S |
|---|---|---|---|
| WF-09 | **Catálogo, categorías y atributos (`V7__catalog_complete.sql`, parte 1).** Tablas `catalog` (`default_currency`, `default_locale`), `category` (`parent_id`, `path`, `status`), `product_attribute` (`name`, `type`, `unit`, `filterable`); añade `product.catalog_id` (nullable → backfill → `NOT NULL`, FK a `catalog`) para que `Product` tenga el `catalogId` del modelo (`02` §4.4). Agregado `Catalog`; `Category` con `path` materializado y prohibición de ciclos; `ProductAttribute`; API `/api/v1/catalogs`, `/catalogs/{id}/categories`, `/attributes`; eventos `CatalogCreated`, `CategoryCreated`. | Mover una categoría a un descendiente → `422 CATEGORY_CYCLE`; `path` se recalcula para el subárbol; categoría `INACTIVE` no acepta productos publicados; aislamiento por tenant en las tres tablas. | 2 |
| WF-10 | **Producto, SKU y variantes (`V7`, parte 2).** Amplía `product` (`published_at`, `updated_at`; `category_id` y `description` ya existen en V1), `sku` (`tenant_id`, `uom`, `tax_category`, `license_type`, `term_months`, `attributes jsonb`, `version`); crea `sku_attribute_value` (`normalized_value` con índice GIN trigram), `bundle`, `bundle_item`, `product_document` (`DATASHEET`, `MANUAL`, `POLICY`, `CERTIFICATE`), `product_equivalence` (`ALTERNATIVE`, `UPGRADE`, `ACCESSORY`). Agregado `Product` con entidad `Sku`; `Product.addSku`, `activateSku`, `archiveSku` (`publish()` ya existe en el código y se conserva); invariantes: SKU pertenece a un producto y fabricante; publicación exige ≥1 SKU activo; bundle sin ciclos; SKU de suscripción exige `termMonths`; eventos `SkuCreated`, `SkuUpdated`, `ProductArchived`. | Bundle que se contiene a sí mismo, directa o transitivamente → `422 BUNDLE_CYCLE`; `publish()` sin SKU activo → `409 PRODUCT_WITHOUT_ACTIVE_SKU`; `termMonths` nulo en SKU `CLOUD`/suscripción → `422`; `Sku` con `@Version` detecta edición concurrente; no se puede cambiar el `productId` de un SKU. | 4 |
| WF-11 | **Publicación, búsqueda y elegibilidad por partner.** `ProductPublicationService` (`DRAFT → PUBLISHED` + `ProductPublished` por outbox); `CatalogQueryService` con filtros por atributo normalizado (`ram_gb=16`, `storage_gb=512`), texto, categoría, fabricante; `PartnerEligibilitySpec` que limita a SKU de fabricantes con `AuthorizationPolicy` vigente y contrato activo; endpoint `GET /api/v1/catalog/search?q=&attrs=&page=` con `facets` y `eligibleCount`; índice GIN trigram sobre nombre normalizado. | Búsqueda «portátil 16 GB 512 GB» devuelve solo SKU con autorización vigente para el partner; partner sin autorización obtiene conjunto vacío (no `403`); un SKU de fabricante no autorizado no aparece ni en `facets`; 10.000 SKU en local: p95 < 300 ms. | 3 |

**DoD de E3.** Catálogo publicado; búsqueda filtrada por autorización; `ProductPublished` en `outbox_event`; ficha de producto con SKU, atributos y documentos.
**Demo.** Publicar «Portátil empresarial 16 GB / 512 GB» con 2 SKU → buscar como partner autorizado (aparece) y como partner de otro fabricante (no aparece). Mostrar el evento en `outbox_event` sin relay todavía.
**Riesgo.** Búsqueda con `LIKE '%texto%'` sobre 10k SKU. Mitigación: índice trigram desde el inicio y prueba de rendimiento en el mismo paquete.

---

### 5.4 Etapa E4 — Identidad, autorización y auditoría

**Módulos:** 23 (seguridad), 24 (auditoría), 1 (tenancy). **Propiedades:** P-07, P-08. **Depende de:** E1. **Sesiones:** 8. **Gate:** G2.

| ID | Paquete y entregables concretos | Pruebas y criterio de aceptación | S |
|---|---|---|---|
| WF-12 | **Identidad, roles y credenciales (`V8__identity_access.sql`, parte 1).** Tablas `user_account` (`idp_subject`, `status`, `last_login_at`, `token_version`), `role`, `permission`, `role_permission`, `user_role`, `api_credential` (`client_id`, `secret_hash`, `scopes`, `expires_at`). Agregado `UserAccount`; `ApiCredential.issue()` devuelve el secreto una sola vez y guarda `Argon2id` (dos claves activas en rotación); `token_version` en `user_account` invalida tokens emitidos; `JwtTenantConverter` (claim `tid` → `TenantContext`); Spring Security resource server con `issuer-uri` configurable y perfil `local` con emisor de tokens solo para demo; `GET /api/v1/me`; eventos `UserInvited`, `RoleAssigned`, `AccessRevoked`. | Sin token → `401`; token sin `tid` → `401`; `secret_hash` nunca aparece en JSON (`@JsonIgnore` + test); el secreto no se escribe en logs (test con captura de appender); token revocado deja de servir en la siguiente petición; usuario de tenant A con rol de B no obtiene permisos de B. | 3 |
| WF-13 | **Autorización por política y por atributo (`V8`, parte 2).** Tabla `access_policy` (`subject`, `resource`, `action`, `condition_json`, `effect`); `PolicyEvaluator` con condiciones declarativas (`partnerId == resource.partnerId`, `territory in`, `role in`, `tenantMatch`); `PermissionCatalog` (`quote:create`, `order:confirm`, `discount:approve`, `catalog:read`, `invoice:issue`…); `@RequiresPolicy` + `AuthorizationAspect`; denegación → `403 NOT_AUTHORIZED` (sin rol/scope → `403 FORBIDDEN`) con `AuditEvent` del intento; límite de tasa por token/tenant y endpoint → `429 TOO_MANY_REQUESTS` con `Retry-After`; `TenantIsolationTest` parametrizado por endpoint. | Matriz rol × acción de 12 casos con resultado esperado; reseller A no aprueba descuento de B del mismo tenant (`403`); cross-tenant → `404` sin efectos; `platform-admin` cruzando tenant exige política explícita y deja auditoría; el aspecto no intercepta métodos privados ni `domain`. | 3 |
| WF-14 | **Auditoría íntegra con cadena de hash (`V8`, parte 3).** `AuditEvent` append-only: trigger que rechaza `UPDATE`/`DELETE`; `AuditChainService.append()` con `sequence` tomado de `audit_chain_head` con `FOR UPDATE`, `previous_hash` y la fórmula de `05` §7.3: `hash = SHA-256(previous_hash ‖ tenant_id ‖ occurred_at ‖ actor_id ‖ action ‖ resource_type ‖ resource_id ‖ before_hash ‖ after_hash ‖ correlation_id)`; trigger en `audit_chain_head` que solo permite avanzar `last_sequence` (no rebobinar); `@Audited` + `AuditAspect` sobre comandos; `AuditChainVerifier` (job `audit-chain-verify` diario) y `POST /api/v1/audit/verify`; `GET /api/v1/audit-events?resourceType=&resourceId=`. | 20 append concurrentes no dejan huecos ni bifurcan la cadena; un `UPDATE` directo como superusuario rompe la verificación (test); un intento de rebobinar `audit_chain_head` es rechazado por el trigger; `AuditEvent` de una orden permite reconstruir estado, actor y `correlationId`; el trigger impide `DELETE`. | 2 |

> **WF-12 cerrado (25-dic): identidad, roles y credenciales de API.** `V8__identity_access.sql` crea `user_account` (`idp_subject`, `status` INVITED/ACTIVE/SUSPENDED, `token_version`), `role`, `permission`, `role_permission`, `user_role` y `api_credential` (`secret_hash`, `previous_secret_hash` + `previous_secret_expires_at` para dos claves en rotación, `scopes`, `status`), con `CHECK`, únicos por tenant e índices, y RLS `ENABLE + FORCE + tenant_isolation` en las seis. Dominio `identity`: `UserAccount` (`invite`, `bindIdpSubject`, `suspend`, `reactivate`, `revokeSessions`, `markLogin`), `Role` (código normalizado), `Permission` (`recurso:accion`), `ApiCredential` (`issue`, `rotate`, `revoke`, `verify` con clave vigente o anterior dentro de la gracia) y el puerto `SecretHasher`. Aplicación: `IdentityService` (invitar, asignar rol, revocar acceso, conceder permiso, `/me`), `ApiCredentialService` (emisión, rotación con gracia de 24 h, revocación; secreto de 32 bytes `SecureRandom` base64url devuelto una sola vez), `TokenVerifier`. Seguridad: Spring Security resource server (`spring-boot-starter-security` + `spring-boot-starter-oauth2-resource-server`); `nexsys.security.mode=oidc` (producción, exige `issuer-uri` al arrancar) o `local` (solo perfil `local`/pruebas: emisor HS256 con `POST /api/v1/auth/local-token`, `@Hidden` del contrato); claims `sub` (sujeto del IdP = `user_account.idp_subject`), `tid` (tenant, obligatorio), `tv` (`token_version`, obligatorio), `roles`, `scope`; `JwtTenantAuthenticationConverter` rechaza tokens sin `tid` o sin `tv` con `invalid_token` → `401 UNAUTHENTICATED`; `TenantContextFilter` (dentro de la cadena, tras `AuthorizationFilter`) abre `TenantContextHolder` con `tid`, publica `MDC.tenantId`, verifica en base (bajo RLS) que la cuenta existe, está `ACTIVE` y su `token_version` coincide, y enriquece el token con el `userId` local; si no, `401 UNAUTHENTICATED` con el contrato RFC 9457. `ActorId.current()` sale del `userId` verificado y ya no lee cabeceras (`X-Test-Tenant`/`X-Actor-Id` quedan solo en el filtro de pruebas heredado); `IdempotencyFilter` pasa a orden `0` para correr después de la cadena de seguridad. Endpoints: `GET /api/v1/me`; `POST /api/v1/users`, `POST /api/v1/users/{id}/roles`, `POST /api/v1/users/{id}/revoke-access` y `POST`/`rotate`/`DELETE` en `/api/v1/api-credentials` con `@PreAuthorize("hasRole('ADMIN')")`; `POST /api/v1/tenants` exige `PLATFORM_ADMIN`; `/v3/api-docs` y Swagger siguen públicos. Eventos por `OutboxWriter`: `UserInvited` (v1), `RoleAssigned` (v2), `AccessRevoked` (v3) sobre el agregado `UserAccount`. Pruebas: `IdentityApiTest` 10 (401 sin token/sin `tid`/`tv` revocado/identidad ajena, `/me` con roles y permisos, rol de otro tenant no hereda, RBAC `ADMIN`, revocación invalida el token en la siguiente petición, secreto una sola vez y ausente de hashes y logs, emisor local), `IdentityPostgresTest` 4 (RLS sobre las seis tablas y escritura cruzada rechazada; revocación real y cadena de eventos; rotación con dos claves BCrypt reales y vencimiento de la gracia; mismo `sub` en dos tenants son dos usuarios) y unitarias `UserAccountTest` 7, `ApiCredentialTest` 4, `RoleAndPermissionTest` 2; las pruebas HTTP previas (`OrderApiTest`, `OrderPostgresTest`, `TenantApiTest`, `ApiErrorContractTest`) pasan a usar JWT real emitido por `TestAuth`. Decisiones: (1) el hash es **BCrypt** (coste 10) y no Argon2id porque `Argon2PasswordEncoder` exige BouncyCastle y el build corre offline; 05 §7.2 admite ambos y el cambio queda como `TODO(WF-48)` al empaquetar `bcprov`; (2) los repositorios de `identity` filtran por `tenantId` explícito además de la RLS (defensa en profundidad y mismo comportamiento en H2); (3) en una base nueva Flyway aplica `V1…V8…V14_2` en orden; el arnés PostgreSQL local usa `spring.flyway.out-of-order=true` porque la base de pruebas ya tenía `V14_2`; (4) el primer tenant/administrador no tiene endpoint anónimo: se provisiona con `PLATFORM_ADMIN` y, en un despliegue nuevo, con el seed/runbook de WF-48 (deuda declarada). `mvn -B -o verify` con PostgreSQL real: 142 pruebas, 0 fallos, 0 omitidas; `docs/api/openapi.json` pasa a 14 operaciones.

> **WF-13 cerrado (25-dic): autorización por política y por atributo.** `V8_1__access_policy.sql` crea `access_policy` (`subject`, `resource`, `action`, `condition_json` jsonb, `effect`, `priority`, `enabled`, vigencia) con `CHECK`, índice de búsqueda y RLS `ENABLE + FORCE + tenant_isolation`, y alinea `audit_event.correlation_id` a `varchar(64)` para guardar el `X-Correlation-Id` real de la petición (no solo UUID). Dominio `identity`: `AccessPolicy`, `PolicyCondition` (`roleIn`, `in`, `attrEquals`, `tenantMatch`, `crossTenant`, `all`, `any`), `PolicyContext`, `PolicyCandidate`, `PolicyDecision`, `PolicyEvaluator` y `PermissionCatalog` (22 permisos `recurso:accion` y matriz base de 7 roles). Aplicación: `AuthorizationService` (roles efectivos de `user_role` en la base del tenant, no del claim; `DENY` gana; sin política que permita se deniega; auditoría `AuthorizationDenied` / `CrossTenantAccess` en transacción propia `REQUIRES_NEW`), `AccessPolicyService` (`POST/GET /api/v1/access-policies`, auditoría `AccessPolicyDefined`) y `ConditionCodec`. Seguridad: `@RequiresPolicy` + `AuthorizationAspect` (`@Order(200)`, después de `@PreAuthorize`: sin rol → `403 FORBIDDEN`; con rol y política que deniega → `403 NOT_AUTHORIZED`), `RateLimitFilter` (`@Order(-50)`, cubo de fichas por `tenant|sujeto|método ruta`, `429 TOO_MANY_REQUESTS` con `Retry-After`), `ErrorCode.NOT_AUTHORIZED` y `TOO_MANY_REQUESTS`, `SecurityProblemWriter` con `Retry-After`; `@RequiresPolicy` en usuarios, credenciales de API, órdenes y alta de tenant. Pruebas: 40 unitarias (evaluador y condiciones, matriz rol × acción de 19 casos, `AccessPolicy`, `ConditionCodec`, cubo de fichas), `AuthorizationApiTest` 7 (H2: política `DENY`, reseller A no aprueba el descuento de B, roles efectivos de la base frente a claim manipulado, `PLATFORM_ADMIN` cruzando tenant con política explícita), `RateLimitApiTest` 1, `AuthorizationPostgresTest` 2 (RLS de `access_policy`, auditoría en `jsonb` con `correlation_id` de texto y `reason = NO_POLICY`) y `TenantEndpointIsolationTest` 8 (parametrizada por endpoint: `404` sin efectos). `mvn -B -o verify` con PostgreSQL real: **200 pruebas, 0 fallos, 0 omitidas**; `docs/api/openapi.json`: 16 operaciones. Decisiones y deuda: el límite de tasa es en memoria por proceso (Redis en E14); `ActorAttributesResolver` devuelve vacío por defecto y WF-07 lo implementa contra `partner` para `actor.partnerId`; `ordering` y el replay del outbox filtran además por el tenant del contexto (defensa en profundidad que destapó la prueba de aislamiento en H2); el replay manual del outbox aún no lleva `@RequiresPolicy` (WF-40); una `condition_json` ilegible se ignora con log de error y la acción queda denegada por defecto.

> **WF-14 cerrado (25-dic): auditoría íntegra con cadena de hash — cierra E4 y G2.** `V8_2__audit_chain.sql`: trigger `audit_chain_head_monotonic` (rechaza rebobinar `last_sequence`, cambiar de tenant o borrar la cabeza), índice `(tenant_id, resource_type, resource_id, sequence DESC)` y función `tenants_with_audit_events()` `SECURITY DEFINER` para el job diario. Dominio `audit`: `AuditHash` (`v1|prev|tenant|occurred_at|actor|action|resource_type|resource_id|before_hash|after_hash|correlation_id`, con `occurred_at` truncado a microsegundos para que el recálculo tras la base coincida), `AuditChainHead` (secuencia y hash del último evento), `AuditVerification`; puertos `AuditChainHeadRepository` y `AuditRepository.findChain/search`. Aplicación: `AuditChainService` (implementa `shared.audit.AuditRecorder`: append en `REQUIRES_NEW`, cabeza con `SELECT … FOR UPDATE` que serializa los eventos concurrentes del tenant, reintento único si dos transacciones crean la cabeza a la vez, `before_hash`/`after_hash` = SHA-256 del JSON sellado), `AuditChainVerifier` (`SEQUENCE_GAP`, `LINK_MISMATCH`, `HASH_MISMATCH`, `HEAD_MISMATCH`), `AuditQueryService` (página ≤ 200), `AuditChainVerifyJob` (cron `nexsys.audit.verify-cron`, 03:45 diario). `@Audited` + `AuditAspect` (`@Order(300)`, `@AfterReturning`: solo si el método terminó bien) en `IdentityService` (invite/assignRole/revokeAccess), `ApiCredentialService` (issue/rotate/revoke) y `OrderService` (confirm/cancel), con `shared.audit.AuditPayload` en `UserResponse` y `OrderResponse`. API: `POST /api/v1/audit/verify` (`audit:verify`) y `GET /api/v1/audit-events` (`audit:read`, filtros `resourceType`/`resourceId`, `page`, `size`), ambos `ADMIN`; `PermissionCatalog` añade `AUDIT_READ` y `AUDIT_VERIFY` a `ADMIN`. Pruebas: `AuditHashTest` 4, `AuditApiTest` 5 (H2: evento encadenado al invitar, verificación válida, `403 FORBIDDEN`/`NOT_AUTHORIZED`, evento alterado → `HASH_MISMATCH` en su secuencia, `OrderConfirmed` con estado/actor/correlationId, paginación y límites), `AuditChainPostgresTest` 4 (20 append concurrentes sin huecos ni bifurcación con la cabeza al día, triggers que rechazan UPDATE/DELETE/rebobinar, UPDATE directo con el trigger desactivado por el rol administrador → `HASH_MISMATCH`, función de tenants del job); `mvn -B -o verify` con PostgreSQL real: **213 pruebas, 0 fallos, 0 omitidas**; `docs/api/openapi.json`: 18 operaciones. Deuda y límites: la cadena no detecta por sí sola un truncado de los últimos eventos con la cabeza rebobinada (el trigger lo impide y la exportación WORM/SIEM es la prueba externa, 05 §7.3); `tenants_with_audit_events()` y `purge_expired_idempotency` requieren que el dueño de la función tenga `BYPASSRLS` (rol de migraciones) porque las tablas tienen RLS `FORCE`; el job no corre en H2 (la función es de PostgreSQL) y se prueba por piezas; `@Audited` no sella `before` cuando el método no recibe un `AuditPayload`; el `AuditChainVerifyJob` no persiste el resultado (la alerta y el dashboard son WF-49).

**DoD de E4.** Aislamiento probado por endpoint; matriz de autorización; cadena de auditoría verificable y rota detectable; `@Audited` y `403 NOT_AUTHORIZED` quedan disponibles para los comandos de E2 y E3 (E4 va antes de E2).
**Demo.** Partner A intenta leer cotización de partner B → `404`; intenta aprobar descuento ajeno → `403`; `POST /audit/verify` devuelve `valid: true`; se altera una fila por SQL y devuelve `valid: false` con el `sequence` roto.
**Riesgo.** Seguridad como capa añadida al final. Mitigación: E4 se ejecuta antes de E2 para que la red comercial, Pricing y Órdenes nazcan con identidad y permisos.

---

## 6. Macro-fase 2 — Motor transaccional

### 6.1 Etapa E5 — Pricing Engine y descuentos

**Módulos:** 6 (pricing), 7 (descuentos). **Propiedades:** P-04, P-05, P-06, P-07. **Depende de:** E2, E3, E4. **Sesiones:** 15. **Gate:** G3.

| ID | Paquete y entregables concretos | Pruebas y criterio de aceptación | S |
|---|---|---|---|
| WF-15 | **Cálculo determinista de precio (`V9__pricing_engine.sql`).** Tabla `price_calculation` inmutable (`id`, `tenant_id`, `partner_id`, `sku_id`, `quantity`, `term_months`, `currency`, `base_price`, `discount_total`, `final_price`, `breakdown_json`, `price_list_version`, `inputs_hash`, `calculated_at`, `valid_until`); agregado `PriceCalculation` sin setters; `PriceCalculationService.calculate(PriceQuery)`; `InputsHash` = SHA-256 de la representación canónica de tenant, partner, sku, cantidad, término, moneda, fecha de cálculo, lista+versión e ids de reglas; `validUntil = min(priceList.validTo, reglas.validTo, asOf + TTL)`; `POST /api/v1/pricing/calculations` (`201`), `GET /{id}`, `GET /{id}/explain`; evento `PriceCalculated`. | Mismos insumos y misma versión → mismo `inputsHash` y mismo `finalPrice` (replay tras reiniciar la JVM); cambiar cantidad, término o fecha → hash distinto; no existe endpoint de edición ni borrado del cálculo; `breakdownJson` contiene los 7 pasos numerados; `Money` rechaza mezclar monedas. | 4 |
| WF-16 | **Resolución de lista, reglas y precedencia.** Tabla `price_rule` (`id`, `tenant_id`, `price_list_id`, `rule_type`, `scope`, `scope_ref`, `priority`, `conditions_json`, `adjustment_type`, `value`, `stackable`, `valid_from`, `valid_to`); `price_list` += `partner_tier`, `is_public`; `PriceListResolver` (paso 1: lista de contrato vigente → lista por tier → lista pública; versión vigente a la fecha); `PriceBasisCalculator` (`PER_UNIT`, `PER_SEAT`, `PER_TERM` con `termMonths`); `PriceRuleEngine` (filtro por vigencia; orden por prioridad ascendente y, en empate, especificidad SKU > producto > categoría > fabricante; `stackable` se apila; la primera no apilable se aplica y corta su ámbito); `PriceListPublished` versiona: una lista publicada no se edita, se crea versión nueva con `version + 1`; `PricingBreakdown` como estructura de pasos. | Regla no apilable corta solo su ámbito, no las de otro fabricante; empate de prioridad resuelto por especificidad; lista vencida no se usa; la versión usada queda en el cálculo; prueba de propiedad: permutar el orden de entrada de las reglas no cambia el resultado; cambiar una regla y recalcular produce hash distinto. | 4 |
| WF-17 | **Descuentos, promociones y aprobaciones (`V10__discounts.sql`).** Tablas `discount_policy` (`tenant_id`, `manufacturer_id`, `partner_tier`, `max_percent`, `requires_approval_above`, `status`), `promotion`, `discount_request` (`quote_id`, `quote_version_id`, `requested_by`, `requested_percent`, `reason`, `status`, `approver_id`, `decided_at`); índice único parcial `UNIQUE (quote_version_id) WHERE status = 'APPROVED'`. `DiscountService.apply(...)`: `maxPercent` es tope duro (`422 DISCOUNT_ABOVE_MAX`); la parte automática se aplica hasta `requiresApprovalAbove`; el excedente queda `PENDING_APPROVAL` y **no se aplica**; `approveDiscount` / `rejectDiscount` con guardas (`approver ≠ requester` → `403 SELF_APPROVAL_FORBIDDEN`; estado `PENDING_APPROVAL`); eventos `DiscountRequested`, `DiscountApproved`, `DiscountRejected`; la misma transacción escribe `quote_approval` (historial con `approverId`, `status`, `reason`, `decidedAt`) y mueve la `QuoteVersion` a `PENDING_APPROVAL` o la deja lista para la versión nueva con el descuento aplicado. | Dos aprobaciones concurrentes de la misma versión → una `200` y una `409`; autoaprobación → `403`; descuento 12 % con umbral 10 % y tope 20 %: 10 % se aplica y 2 % queda pendiente; aprobar el excedente obliga a nuevo cálculo con hash distinto; descuento 25 % → `422`; aprobador sin permiso `discount:approve` → `403`. | 4 |
| WF-18 | **Moneda, impuestos y redondeo (`V11__money_fx_tax.sql`).** Tablas `fx_rate` (`base`, `quote`, `rate`, `rate_date`, `source`), `tax_rate` (`country`, `tax_category`, `rate`, `valid_from`, `valid_to`), `currency_config` (`currency`, `minor_units`, `valid_from`, `valid_to`). `CurrencyRegistry` (escala y decimales por moneda), `RoundingPolicy` (`HALF_UP` a la escala de la moneda; residuo asignado a la línea de mayor importe), `FxRateService.convert(money, target, date)` con tasa registrada obligatoria, `TaxCalculator` por `tax_category` y país, `Money.allocate(...)` para repartir residuos; `Money` extendido con `times`, `minus` (resultado ≥ 0), `allocate`, `min`; el piso de precio se evalúa sobre `BigDecimal` firmado antes de construir el `Money` final (`05` §4.2). | Propiedades (jqwik): `sum(line.total) == total`; tres líneas con fracciones de centavo → `roundingAdjustment` visible y asignado a la línea mayor; suma de `allocate` igual al total; tasa no vigente o inexistente → `422 FX_RATE_UNAVAILABLE`; `Money` de monedas distintas no suma; impuesto exento = 0. | 3 |

**DoD de E5.** `POST /pricing/calculations` devuelve `breakdown` de 7 pasos, `priceListVersion`, `validUntil` e `inputsHash`; replay idéntico; ningún descuento fuera de política se aplica sin aprobación; impuestos y redondeo cuadran al centavo.
**Demo.** SKU de suscripción, 100 asientos, 12 meses → lista de contrato → volumen 8 % → umbral 10 % → excedente 2 % pendiente → aprobación → nueva versión de cálculo explicada paso a paso.
**Riesgo.** Meter reglas de descuento dentro del módulo de cotización. Mitigación: `DiscountRequest` pertenece a `pricing`; `sales` solo lo referencia por id.

---

### 6.2 Etapa E6 — Inventario y disponibilidad

**Módulos:** 9 (inventarios), 10 (disponibilidad). **Propiedades:** P-03, P-11, P-04. **Depende de:** E3. **Sesiones:** 8. **Gate:** G3.

| ID | Paquete y entregables concretos | Pruebas y criterio de aceptación | S |
|---|---|---|---|
| WF-19 | **Nodos, stock y movimientos (`V12__inventory.sql`, parte 1).** Tablas `inventory_node` (`WAREHOUSE`, `DROP_SHIP`, `MANUFACTURER`, `VIRTUAL`), `stock_item` (`tenant_id`, `on_hand`, `reserved`, `allocated`, `safety_stock`, `version`, `CHECK (on_hand >= 0 AND reserved >= 0 AND allocated >= 0 AND safety_stock >= 0 AND on_hand >= reserved + allocated + safety_stock)`), `stock_movement` (`IN`, `OUT`, `RESERVE`, `RELEASE`, `ADJUST`, `RETURN`; `reference_type`, `reference_id`), `availability_promise` (`atp`, `lead_time_days`, `backorder_allowed`, `source`, `observed_at`); `stock_reservation` (`order_id`, `order_line_id`, `quantity`, `status`, `expires_at`). Todas las tablas de la etapa nacen con `tenant_id` y su política RLS en la misma migración. Agregado `InventoryNode` + `StockItem` con `@Version`; `StockLedger` (todo cambio deja movimiento); comandos `receiveStock`, `adjustStock`, `recordOutbound`. | Ajuste que deja `on_hand` por debajo de `reserved + allocated + safety_stock` → `409 INSUFFICIENT_STOCK`; todo cambio de `on_hand` produce exactamente un `StockMovement` (`sum(movements) == on_hand` por propiedad); `@Version` detecta edición concurrente; movimiento `ADJUST` negativo con motivo obligatorio. | 2 |
| WF-20 | **Reserva condicional y no sobreventa (`V12`, parte 2).** `StockReservationService.reserve(orderLineId, skuId, qty)`: sentencia única `UPDATE stock_item SET reserved = reserved + :qty, version = version + 1 WHERE id = :id AND tenant_id = :tid AND on_hand - reserved - allocated - safety_stock >= :qty` (SQL nativo, sin lectura previa); recorrido determinista de nodos (preferido → alternos autorizados); si 0 filas en todos → `INSUFFICIENT_ATP` o `BACKORDER` si `backorder_allowed`; índice único parcial `stock_reservation(order_line_id) WHERE status IN ('HELD','CONFIRMED')`; `confirm(reservationId)` y `release(reservationId)` idempotentes; `confirm` mueve `reserved → allocated` en la misma transacción; `release` resta `reserved` (si `HELD`) o `allocated` (si `CONFIRMED`); eventos `InventoryReserved`, `InventoryReleased`. | Dos hilos con barrera (`CyclicBarrier`) reservan el último ATP → exactamente uno gana, el otro `409 INSUFFICIENT_ATP`; el `UPDATE` que devuelve 0 filas prueba el camino al nodo alterno; dos reservas activas para la misma línea → violación de índice único traducida a `409`; `confirm` mueve `reserved → allocated` y deja `on_hand` igual; `release` dos veces no libera dos veces; la prueba corre en PostgreSQL real (Testcontainers), no H2. | 3 |
| WF-21 | **ATP, backorder y barrido de expiración.** `AvailabilityService.get(skuId, partnerId)`: `atp`, `leadTimeDays`, `observedAt`, `source`, `backorderAllowed` (nunca ATP sin `observedAt`); `BackorderService.create(orderLineId, qty, reason)` y `resolve(orderId)` al llegar stock (reserva, confirma y publica `InventoryReserved`; la transición `BACKORDER → ALLOCATED` la ejecuta Ordering en WF-28); job `expire-reservations` cada 60 s, lote 500, `FOR UPDATE SKIP LOCKED`: `HELD` con `expires_at < now()` → `EXPIRED`, movimiento `RELEASE` que **resta** `reserved` y `InventoryReleased(reason=EXPIRED)`; job `reconcile-stock` diario (`stock_item.on_hand` ↔ suma de `stock_movement`; discrepancia → `ADJUST` auditado y `ReconciliationMismatch`); métricas `reservation_expired_total` y `reservation_expiry_lag_seconds`; endpoint `GET /api/v1/availability/{skuId}`. | Dos instancias del job en paralelo procesan cada reserva una sola vez (`SKIP LOCKED`); reserva vencida libera exactamente una vez; `InventoryReleased` se emite por outbox (cuando el relay exista, WF-30); backorder solo si `backorder_allowed = true`; `observedAt` presente en toda respuesta (test de contrato); `reconcile-stock` detecta una diferencia inyectada. | 3 |

**DoD de E6.** No sobreventa bajo concurrencia real; ATP con timestamp y fuente; expiración automática con job; restricciones `CHECK` e índice único probados.
**Demo.** Dos terminales con `curl` en paralelo por la última unidad: una recibe `201`, la otra `409 INSUFFICIENT_ATP`; se fuerza el vencimiento de una reserva y el job la libera, devolviendo el ATP.
**Riesgo.** Resolver la reserva con «leer, calcular en Java y guardar». Mitigación: la prueba de dos hilos es obligatoria y falla si se implementa con lectura previa.

---

### 6.3 Etapa E7 — Carrito, cotización versionada e idempotencia HTTP

**Módulos:** 11 (carrito), 12 (cotizaciones). **Propiedades:** P-02, P-04, P-06, P-07. **Depende de:** E5, E6. **Sesiones:** 11. **Gate:** G4. **Orden de ejecución:** WF-22 → WF-23 → WF-24 → WF-29.

| ID | Paquete y entregables concretos | Pruebas y criterio de aceptación | S |
|---|---|---|---|
| WF-22 | **Carrito con recálculo y expiración (`V13__sales_cart_quotes.sql`, parte 1).** Tablas `cart` (`partner_id`, `end_customer_id`, `currency`, `status`, `expires_at`, `version`), `cart_line` (`sku_id`, `quantity`, `term_months`, `price_calculation_id`, `status`). Agregado `Cart` (`ACTIVE`, `EXPIRED`, `CONVERTED`); `CartService.addLine` consulta Pricing (nuevo cálculo si cambió cantidad o término) y Availability; `recalculate` marca líneas con precio vencido; `expiresAt` configurable (72 h por defecto); job `expire-carts` cada 15 min (lote 500, cursor) marca `EXPIRED` y emite `CartExpired`; API `POST /api/v1/carts`, `POST /carts/{id}/lines`, `DELETE /carts/{id}/lines/{lineId}`, `POST /carts/{id}/recalculate`; evento `CartExpired`; `CartPricingPort` como puerto hacia `pricing`. | Agregar línea con precio vencido genera cálculo nuevo y deja la línea marcada; cantidad 0 o negativa → `422`; carrito de otro partner → `404`; recalcular no modifica `PriceCalculation` previos (inmutabilidad); carrito `EXPIRED` rechaza `addLine` con `409 CART_EXPIRED`. | 2 |
| WF-23 | **Cotización versionada e inmutable (`V13`, parte 2).** Tablas `quote` (`partner_id`, `end_customer_id`, `currency`, `status`, `current_version`, `created_by`), `quote_version` (`quote_id`, `version_number`, `status`, `subtotal`, `discount_total`, `tax_total`, `total`, `valid_until`, `snapshot_hash`, `created_at`), `quote_line` (`sku_id`, `quantity`, `term_months`, `unit_price`, `discount_percent`, `discount_amount`, `tax_rate`, `tax_amount`, `total`, `price_calculation_id`, `availability_snapshot_id`), `quote_approval` (historial de decisiones, propiedad de Sales), `quote_transition` (`quote_id`, `quote_version_id`, `from_status`, `to_status`, `reason`, `actor_id`, `occurred_at`; append-only). Agregado `Quote` + `QuoteVersion` inmutable (sin setters; constructor de fábrica); `snapshotHash` = SHA-256 de la serialización canónica de líneas + cálculos + moneda + totales (orden de líneas por `sku_id`, `termMonths` y `priceCalculationId`); `validUntil = min(priceCalculation.validUntil, taxRate.validTo)`; `Quote.createFromCart(cart)` → versión 1; API `POST /api/v1/quotes` (desde carrito), `POST /api/v1/quotes/{id}/versions` crea versión nueva y marca la anterior `SUPERSEDED`, `GET /api/v1/quotes/{id}`, `GET /quotes/{id}/versions/{n}`; eventos `QuoteCreated`, `QuoteVersioned`; `UNIQUE (quote_id, version_number)`; expone `ETag` con la versión y exige `If-Match` en `PATCH`/`PUT` → `412 PRECONDITION_FAILED`. | No existe endpoint que modifique una versión (probado con `PUT`/`PATCH` → `405`); cambiar cantidad crea v2 y v1 conserva totales y hash; `snapshotHash` reproducible desde la base; línea con cálculo vencido → `409 PRICE_EXPIRED` al crear versión; `versionNumber` concurrente no duplica (índice único). | 3 |
| WF-24 | **Aprobación, estados y vigencia.** `QuoteStateMachine`: `DRAFT → PENDING_APPROVAL → APPROVED → SENT → ACCEPTED → CONVERTED`; alternos `REJECTED`, `EXPIRED`, `SUPERSEDED`, `CANCELLED`; guardas por comando: `sendQuote` (solo `APPROVED` o `DRAFT` sin descuento pendiente), `acceptQuote` (solo `SENT` y `now < validUntil`), `rejectQuote`, `cancelQuote`; `DiscountService` (pricing) llama en la misma transacción al puerto público `QuoteApprovalPort` de Sales: aprobar crea una versión N+1 recalculada con el descuento aprobado en `APPROVED`, marca N como `SUPERSEDED` y registra `QuoteApproval(APPROVED)` sobre N; rechazar deja N en `REJECTED` y registra `QuoteApproval(REJECTED)`; job `expire-quotes` cada 15 min (lote 500); eventos `QuoteApproved`, `QuoteSent`, `QuoteAccepted`, `QuoteExpired`; índice único parcial de aprobación por versión. | `SENT → CONVERTED` directo → `409 ILLEGAL_STATE_TRANSITION` y el estado no cambia; aceptar vencida → `409 QUOTE_EXPIRED`; aprobación fuera de política → `403`; aprobar un 12 % con umbral 10 % y tope 20 % crea la versión N+1 con hash distinto y N queda `SUPERSEDED`; rechazar deja N `REJECTED`; `expire-quotes` dos veces no duplica `QuoteExpired`; toda transición deja fila append-only en `quote_transition` con actor y motivo; el índice único parcial de aprobación por versión es el de `discount_request` (WF-17); `quote_approval` solo registra decisiones y solo lo escribe Sales. | 3 |
| WF-29 | **Idempotencia HTTP en el borde.** `IdempotencyFilter` + `IdempotencyService`: `Idempotency-Key` (`UUID`/`ULID`, 16–64 caracteres) obligatorio en los comandos de la matriz de `05` §3.1 (todos anotados `@Idempotent`); hash SHA-256 de método + ruta + `tenant_id` + cuerpo canónico (claves ordenadas, sin espacios); `idempotency_record` se inserta `IN_PROGRESS` en la misma transacción que el efecto; misma clave y mismo hash con `COMPLETED` → respuesta exacta con `Idempotency-Replayed: true`; `IN_PROGRESS` → `409 IDEMPOTENCY_IN_PROGRESS` + `Retry-After: 1`; hash distinto → `422 IDEMPOTENCY_KEY_REUSED`; TTL 24 h y job `purge-idempotency`; límite de cuerpo de respuesta guardado: 64 KB. | Dos `POST /orders` concurrentes con la misma clave y cuerpo → una sola orden, dos respuestas idénticas; mismo key con cuerpo distinto → `422`; sin key → `400`; tras TTL la clave se trata como nueva; la clave pertenece al tenant (tenant B no colisiona con A); si el caso de uso lanza excepción no se guarda respuesta `COMPLETED`. | 3 |

**DoD de E7.** Versión inmutable y trazable a `PriceCalculation`; estados y vigencia con guardas; expiración automática; filtro de idempotencia con clave por tenant y respuesta reproducible.
**Demo.** Carrito con 50 portátiles → cotización v1 → se cambia a 60 → v2 (v1 intacta) → descuento 12 % con umbral 10 % → aprobación crea v3 con el descuento aplicado y v2 queda `SUPERSEDED` → `SENT` → `ACCEPTED`; `POST /orders` sin clave responde `400` y con clave se reintenta sin duplicar.
**Riesgo.** Aprobar un descuento mutando la versión pendiente en vez de crear una nueva. Mitigación: `QuoteVersion` no tiene setters y la prueba de WF-24 verifica que N queda `SUPERSEDED` y N+1 tiene hash distinto.

---

### 6.4 Etapa E8 — Orden, crédito y consistencia transaccional

**Módulos:** 13 (órdenes de compra), 14 (order management). **Propiedades:** P-01, P-02, P-04, P-07. **Depende de:** E6, E7. **Sesiones:** 17. **Gate:** G4.

| ID | Paquete y entregables concretos | Pruebas y criterio de aceptación | S |
|---|---|---|---|
| WF-25 | **Conversión cotización → orden.** `QuoteConversionService.convert(quoteId, versionNumber, idempotencyKey)` valida `ACCEPTED`, vigencia y ausencia de orden previa; delega en `ordering.OrderFactory.fromQuote(...)` con precios congelados; crea orden `PENDING_VALIDATION` y marca la versión `CONVERTED`; restricción `UNIQUE (tenant_id, quote_version_id) WHERE quote_version_id IS NOT NULL`; `POST /api/v1/quotes/{id}/versions/{n}/convert` con `Idempotency-Key` obligatorio; evento `QuoteConverted`. | Sin `Idempotency-Key` → `400 IDEMPOTENCY_KEY_REQUIRED`; versión no aceptada → `409 QUOTE_NOT_ACCEPTED`; segunda conversión con clave distinta → `409 QUOTE_ALREADY_CONVERTED`; la orden creada referencia `quote_version_id` y conserva los totales de la versión; la restricción única se prueba con dos hilos (requiere WF-29 de E7 en main). | 3 |
| WF-26 | **Orden de venta y máquina de estados (`V14__ordering.sql`).** Tablas `sales_order` (`tenant_id`, `partner_id`, `end_customer_id`, `quote_id`, `quote_version_id`, `customer_po_id`, `status`, `currency`, `subtotal`, `discount_total`, `tax_total`, `total`, `fx_rate`, `fx_rate_date`, `fx_source`, `credit_status`, `idempotency_key`, `version`), `sales_order_line` (`tax_rate`, `reservation_id`, `status`), `order_status_history` (`from_status`, `to_status`, `reason`, `actor_id`, `occurred_at`), `order_fulfillment`. Agregado `SalesOrder`: `DRAFT → PENDING_VALIDATION → CONFIRMED → ALLOCATED → PARTIALLY_FULFILLED → FULFILLED → INVOICED → CLOSED`; alternos `ON_HOLD`, `BACKORDER`, `CANCELLED`, `RETURNED`; `confirmOrder` exige crédito y reserva `HELD`/`CONFIRMED` por línea (o backorder autorizado); `cancelOrder` libera reservas y cupo; `OrderStatusHistory` en cada transición; eventos `OrderDraftCreated` (al crear el `DRAFT`), `OrderPlaced` (en `submit`), `OrderConfirmed`, `OrderAllocated`, `OrderCancelled`; API `POST /api/v1/orders`, `GET /orders/{id}`, `POST /orders/{id}/confirm`, `POST /orders/{id}/cancel`; expone `ETag` con la versión y exige `If-Match` en `PATCH`/`PUT` → `412 PRECONDITION_FAILED`. | Transición ilegal → `409` sin cambio de estado; confirmación concurrente: una gana y la otra recibe `409` (`ILLEGAL_STATE_TRANSITION` al releer la orden ya confirmada, o `CONCURRENT_MODIFICATION` con `Retry-After: 1` si agota 3 reintentos con backoff 20/60/150 ms); `OrderStatusHistory` contiene cada transición con actor; `cancelOrder` con reserva confirmada la libera y emite `InventoryReleased`; orden `DRAFT` no se puede confirmar sin líneas; `fxRate` se congela al confirmar y la factura lo reutiliza. | 4 |
| WF-27 | **Crédito, cupo y validación de partner (`V14__ordering.sql`, parte 2).** Tablas `credit_account` (`tenant_id`, `partner_id`, `currency`, `limit_amount`, `reserved_amount`, `consumed_amount`, `version`; `UNIQUE (tenant_id, partner_id, currency)`; RLS en la misma migración) y la vista `credit_exposure` (proyección de `reserved_amount + consumed_amount`). `CreditService.check(partnerId, currency, amount)` valida `risk_status`, moneda y cupo disponible (`limit_amount - reserved_amount - consumed_amount`); `CreditAccount` con `@Version` y `UPDATE` condicional para reservar, consumir, liberar y aplicar pagos (05 §2.6, P-17); `confirmOrder` reserva el cupo en la misma transacción que confirma; la emisión de factura lo consume; `cancelOrder`/nota crédito lo libera; errores `CREDIT_LIMIT_EXCEEDED`, `PARTNER_BLOCKED`, `CREDIT_CURRENCY_MISMATCH`, `OVERPAYMENT`; `GET /api/v1/partners/{id}/credit`; job diario `reconcile-credit` contra el ERP; evento `CreditLimitExceeded`. | Orden que excede el cupo → `409 CREDIT_LIMIT_EXCEEDED` y rollback completo (sin orden, sin reserva, sin evento); cancelar libera cupo; dos órdenes concurrentes por el último cupo → una gana y la otra `409` (P-17); partner bloqueado no confirma aunque tenga cupo; moneda distinta → `422 CREDIT_CURRENCY_MISMATCH`; el libro de cupo queda cuadrado tras reservar, consumir y liberar. | 3 |
| WF-28 | **Órdenes de compra y fulfillment.** Completa `supplier_purchase_order`; tablas `purchase_order` (`CUSTOMER`, `SUPPLIER`; `po_number`, `supplier_id`, `external_ref`); `CustomerPurchaseOrder` como documento de referencia (no reemplaza la orden interna); `PurchaseOrderService.issueSupplierOrders(order)`: agrupa líneas por proveedor y crea PO en `DRAFT` (no se confirma si el proveedor está inactivo); `OrderFulfillment` (`STOCK`, `DROP_SHIP`, `PROVISIONING`) por línea desde `allocateOrder`; `allocateOrder` mueve la orden `CONFIRMED → ALLOCATED` sin tocar contadores (la reserva ya pasó `reserved → allocated` al confirmar); `BackorderService.resolve(orderId)` (Inventory) reserva y confirma la línea cuando llega stock y publica `InventoryReserved`; el consumidor de Ordering (`BackorderAllocationHandler`) mueve `BACKORDER → ALLOCATED`; eventos `PurchaseOrderIssued`; API `POST /api/v1/orders/{id}/allocate`, `/api/v1/purchase-orders`. | Orden con líneas de dos proveedores → dos PO; proveedor inactivo → `409 SUPPLIER_INACTIVE`; una línea puede tener fulfillments parciales; la PO del cliente no altera totales ni estado de la orden; `po_number` único por tenant; una orden en `BACKORDER` con llegada de stock pasa a `ALLOCATED` y emite `InventoryReserved`. | 3 |
| WF-30 | **Outbox, relay e inbox.** `OutboxWriter.append(...)` escribe en la misma transacción del caso de uso (mismo `EntityManager`, sin llamada a Kafka) con `aggregateVersion` incremental por agregado, `correlationId` y `causationId`; `OutboxRelay` reclama lote de 100 con `FOR UPDATE SKIP LOCKED` **sin reclamar un evento si hay otro anterior del mismo `aggregateId` en `PENDING`, `PUBLISHING` o `FAILED`**, marca `PUBLISHING` con `locked_until = now() + 30 s`, publica en Kafka con clave `tenantId:aggregateId` y sobre `EventEnvelope` con los campos de ADR-10, y al confirmar marca `PUBLISHED` + `published_at`; `outbox-sweeper` cada 30 s libera `PUBLISHING` huérfano > 2 min y recalcula `next_attempt_at`; 10 intentos → `FAILED` + alerta, y un `FAILED` bloquea a los posteriores del mismo agregado hasta replay; `POST /api/v1/integrations/outbox/{id}/replay` con el mismo `eventId`; `InboxConsumer` base: `INSERT INTO inbox_message ... ON CONFLICT DO NOTHING` en la misma transacción del handler; `eventVersion` desconocido → DLQ; topics `nexsys.<contexto>.<evento>.v1`; Kafka por Testcontainers en integración. | Matar el relay entre publicar y marcar → otro relay republica → el consumidor recibe dos veces y produce un solo efecto (inbox); rollback de `confirmOrder` no deja orden ni `outbox_event`; dos relays concurrentes no reclaman la misma fila ni publican fuera de orden eventos del mismo agregado; 10 fallos → `FAILED`, los posteriores del mismo agregado esperan, y el replay manual funciona con el mismo `eventId`; evento con `eventVersion` futura va a DLQ; `outbox_event` tiene `tenant_id` en todo evento de negocio; el sobre contiene `correlationId`, `causationId` y `aggregateVersion`. | 4 |

**DoD de E8.** Vertical slice completo: cotización aceptada → orden → reserva → confirmación → evento publicado → consumidor idempotente. Pasan las pruebas obligatorias 1–5, 11 y 13 de `05_robustez.md` §10.1.
**Demo.** 50 portátiles: cotización aceptada, conversión con clave (segunda con otra clave → `409 QUOTE_ALREADY_CONVERTED`), `POST /orders` repetido con la misma clave (misma orden, `Idempotency-Replayed: true`), `confirm` mueve `reserved → allocated` y reserva cupo, `outbox_event` pasa a `PUBLISHED`, consumidor de prueba procesa dos veces sin duplicar; luego se cancela y el stock y el cupo vuelven.
**Riesgo.** Publicar en Kafka dentro de la transacción o con `@TransactionalEventListener` después del commit sin outbox. Mitigación: la prueba de rollback de WF-30 es bloqueante. Segundo riesgo: recalcular el precio al convertir en vez de congelar el de la versión aceptada; la conversión lee `quote_line.unit_price` y un test verifica que cambiar la lista después de aceptar no altera la orden.

> **Estado de E8 al 25-dic (Corte A + WF-30 cerrado).** WF-26, WF-29 y WF-30 implementados y probados contra PostgreSQL real (V14, V14_1 y V14_2 aplicadas por Flyway; 112 pruebas verdes, 0 omitidas). `SalesOrder` es un agregado JPA con `@Version` y métodos `submit`/`confirm`/`allocate`/`hold`/`resume`/`cancel`; cada transición agrega una fila a `order_status_history` con actor y motivo. `create` emite `OrderDraftCreated` y `submit` emite `OrderPlaced` (fix pack 24-dic, D-01). `OrderController` expone `POST /api/v1/orders` (marcado `@Idempotent`), `GET /orders/{id}`, `POST /orders/{id}/confirm` y `POST /orders/{id}/cancel`. `OptimisticRetryExecutor` reintenta 3 veces con backoff de 20/60/150 ms más jitter y luego responde `409 CONCURRENT_MODIFICATION` con `Retry-After: 1`. `IdempotencyFilter` + `IdempotencyService` + `RequestFingerprint`: SHA-256 de método + ruta + `tenant_id` + cuerpo canónico (claves ordenadas, sin espacios); el registro se inserta `IN_PROGRESS` en la misma transacción que el efecto; misma clave y huella con `COMPLETED` → respuesta guardada con `Idempotency-Replayed: true`; huella distinta → `422 IDEMPOTENCY_KEY_REUSED`; en curso → `409 IDEMPOTENCY_IN_PROGRESS`; TTL 24 h; límite de 64 KB sobre la respuesta guardada; `IdempotencyPurgeJob` diario en lotes de 5000 mediante `purge_expired_idempotency`, función `SECURITY DEFINER` de V14 porque la purga cruza tenants y RLS se lo impide al rol de aplicación.
>
> **Alcance acotado del corte, dicho sin adornos.** E6/E7, WF-25 y WF-27 no existen todavía: `confirm` verifica crédito y reserva a través de los puertos `CreditCheckPort` y `StockReservationPort` con stubs documentados (`StubCreditCheckAdapter`, `StubStockReservationAdapter`); `sales_order_line.reservation_id` es nullable y sin FK; las líneas llegan explícitas en el `POST` (no hay conversión de cotización); `allocate` existe en el agregado con prueba de dominio pero sin endpoint hasta WF-28/E10, y `OrderAllocated` se emite solo a nivel de dominio. La confirmación concurrente real sobre PostgreSQL devuelve una `200` y una `409` (`ILLEGAL_STATE_TRANSITION` al releer la orden ya confirmada, o `CONCURRENT_MODIFICATION` si el conflicto persiste); el agotamiento de los 3 reintentos se prueba de forma determinista en `OptimisticRetryExecutorTest` (4 intentos, esperas dentro de 20–39/60–79/150–169 ms) y la protección `@Version` en `OrderPostgresTest`. WF-12 (JWT) no existe: en pruebas el tenant lo abre un filtro de test (`X-Test-Tenant`) y el actor viaja en `X-Actor-Id` (por defecto `ActorId.SYSTEM`); ambos se reemplazan por los claims del token en WF-12.
>
> **WF-30 cerrado (25-dic): outbox, relay, sweeper, replay e inbox.** `V14_1__outbox_relay.sql` (reclamo con `FOR UPDATE SKIP LOCKED`, `outbox-sweeper`, replay) y `V14_2__outbox_envelope.sql` (`outbox_event` += `aggregate_version`, `correlation_id`, `causation_id`; único `(tenant_id, aggregate_id, aggregate_version)`; `claim_outbox_events` reescrita para no reclamar un evento si hay otro anterior del mismo agregado en `PENDING`, `PUBLISHING` o `FAILED`). `OutboxWriter.append` calcula el `aggregateVersion` incremental por agregado dentro de la transacción (lock transaccional `pg_advisory_xact_lock` por agregado en PostgreSQL, `saveAndFlush` para que dos eventos del mismo agregado en una transacción vean el anterior), toma el `correlationId` del MDC de la solicitud (o lo genera) y acepta `causationId` explícito para consumidores; `EventEnvelope` y `EventEnvelopeCodec` llevan `aggregateVersion`, `correlationId` y `causationId` (nulo en una petición raíz), y `KafkaEventPublisher` los añade como cabeceras; `OutboxEventResponse` los expone en el replay. `OutboxRelayPostgresTest` cubre los 8 criterios contra PostgreSQL real con RLS y el rol de aplicación: (1) rollback de `confirm` no deja orden, historial ni `outbox_event`; (2) relay muerto tras publicar → lock vencido → `outbox-sweeper` devuelve a `PENDING` (un intento contado) → el relay republica con el mismo `eventId` → el consumidor recibe dos veces y deja un solo efecto (inbox); (3) dos relays concurrentes no reclaman la misma fila ni publican fuera de orden (`aggregateVersion` 1, 2, 3 por agregado, 10 eventos sin duplicados); (4) 10 fallos → `FAILED` con `last_error`, el evento posterior del mismo agregado queda `PENDING` sin reclamar y el replay manual lo devuelve a `PENDING` con el mismo `eventId` y publica primero el reproducido; (5) `eventVersion` futura → DLQ con evidencia `FAILED` en el inbox y el duplicado no repite efecto; (6) el sobre lleva `correlationId`, `causationId` y `aggregateVersion` y todo evento de negocio tiene `tenant_id`. `correlation_id` es `varchar(64)` porque la cabecera HTTP `X-Correlation-Id` admite tokens de 8–64 caracteres, no solo UUID; `audit_event.correlation_id` (uuid en V1) se alineará en WF-14. Sin Docker en la estación, el broker y la DLQ se sustituyen por `RecordingEventPublisher` y `RecordingDeadLetterSink` (mismo contrato); Kafka por Testcontainers queda para el pipeline con Docker.

---

## 7. Macro-fase 3 — Ingresos recurrentes y cumplimiento

### 7.1 Etapa E9 — Facturación

**Módulos:** 15. **Propiedades:** P-02, P-04, P-05, P-09. **Depende de:** E8. **Sesiones:** 9. **Gate:** G5.

| ID | Paquete y entregables concretos | Pruebas y criterio de aceptación | S |
|---|---|---|---|
| WF-31 | **Factura, líneas y nota crédito (`V15__billing.sql`, parte 1).** Tablas `invoice` (`tenant_id`, `source_type` (ORDER, SUBSCRIPTION, SEAT_CHANGE, RENEWAL), `source_id`, `order_id` nullable, `subscription_id`, `seat_change_id`, `renewal_id`, `invoice_number`, `status`, `currency`, `subtotal`, `tax_total`, `rounding_total`, `total`, `fx_rate`, `fx_rate_date`, `fx_source`, `issued_at`, `due_at`, `external_ref`, `version`), `invoice_line` (`order_line_id` nullable, `description`, `quantity`, `unit_price`, `tax_rate`, `tax_amount`, `rounding_adjustment`, `total`), `credit_note` (`invoice_id`, `reason`, `amount`, `currency`, `status`, `issued_at`), `payment_allocation`. Agregado `Invoice`: `DRAFT → ISSUED → PARTIALLY_PAID → PAID`; alternos `OVERDUE`, `VOID`, `CREDITED`; `issueInvoice(order)` solo si la orden está `FULFILLED` (o `PARTIALLY_FULFILLED` con regla de contrato); `issueSubscriptionInvoice(subscriptionId)` al recibir `SubscriptionActivated`; `issueSeatChangeInvoice(seatChangeId)` (delta positivo) o `issueSeatChangeCreditNote` (delta negativo); `issueRenewalInvoice(renewalId)` al recibir `RenewalCompleted`; `UNIQUE (tenant_id, source_type, source_id)` y `CHECK` de origen único; `UNIQUE (tenant_id, invoice_number)`; eventos `InvoiceIssued`, `CreditNoteIssued`; API `/api/v1/invoices`, `POST /invoices/{id}/credit-notes`. | Factura `ISSUED` no admite modificación (`UPDATE` bloqueado en dominio y `409`); nota crédito mayor al saldo → `422`; doble emisión por reintento o doble entrega del evento → índice único por origen → `409` y un solo documento; orden no cumplida → `409 ORDER_NOT_FULFILLED`; suscripción `ACTIVE` → factura inicial `SUBSCRIPTION`; alta de asientos → factura `SEAT_CHANGE`; baja → nota crédito; renovación → factura `RENEWAL`; `VOID` libera el origen para nueva factura; suma de notas crédito no supera el total. | 4 |
| WF-32 | **Impuestos, moneda, redondeo y numeración (`V15`, parte 2).** `InvoiceCalculator` con `TaxCalculator` (WF-18) y `RoundingPolicy`: `sum(line.total) = invoice.total` y `roundingAdjustment` en la línea de mayor importe; la tasa de impuesto se toma vigente al emitir y se congela en cada línea (`taxRate`, `taxAmount`); `fx_rate`, `fx_rate_date`, `fx_source` obligatorios si la moneda difiere de la del contrato y, en una factura de orden, se reutiliza la tasa congelada en `sales_order`; `InvoiceNumberGenerator` con secuencia por tenant y año (`INV-2026-000123`), documentando que los huecos son aceptables; `external_ref` reservado para la factura fiscal del ERP (el marketplace no es libro mayor). | Tres líneas con fracciones de centavo → totales cuadran y residuo visible (prueba 8 de §10.1); factura en USD con tasa a COP registrada; moneda distinta sin tasa → `422`; numeración concurrente sin duplicados; recálculo de una factura `DRAFT` es idempotente. | 3 |
| WF-33 | **Cartera, vencimientos y pagos.** `PaymentAllocation` con `payment_reference`, `amount`, `allocated_at` y `UNIQUE (tenant_id, payment_reference)`; `applyPayment(invoiceId, amount)` parcial, total y sobrepago (`422 OVERPAYMENT`), con `Idempotency-Key` obligatorio y `@Idempotent` en `POST /api/v1/invoices/{id}/payments`; al pagar, `CreditAccount.consumed_amount -= amount` (05 §2.6); job `invoice-overdue` diario (1000 por lote): `due_at < hoy` y saldo > 0 → `OVERDUE` + `InvoiceOverdue`; vista `ar_aging` (0–30, 31–60, 61–90, 90+); `GET /api/v1/invoices?status=OVERDUE` (`PaymentReceived` lo produce Integration (ERP) y lo consume `applyPayment` vía WF-41). | Pago parcial → `PARTIALLY_PAID`; pago total → `PAID`; pago sobre factura `VOID`/`CREDITED` → `409`; reintento con la misma clave no duplica el pago; job idempotente (dos ejecuciones no duplican eventos); `ar_aging` correcto con reloj fijo; sobrepago no altera saldo y devuelve `422`; el cupo consumido baja con el pago. | 2 |

**DoD de E9.** Una factura por orden; nota crédito trazable; impuestos, moneda y redondeo cuadran al centavo; cartera con vencimiento automático.
**Demo.** Orden `FULFILLED` → factura `INV-2026-000001` con tres líneas y ajuste de redondeo → pago parcial → job de vencimiento la marca `OVERDUE` → nota crédito por ajuste → factura `CREDITED`.
**Riesgo.** Convertir el marketplace en libro mayor. Mitigación: `external_ref` y la regla «la factura fiscal la emite el ERP» quedan escritos en el modelo y en la documentación.

---

### 7.2 Etapa E10 — Suscripciones y renovaciones

**Módulos:** 16 (suscripciones), 17 (renovaciones). **Propiedades:** P-04, P-05, P-09, P-10. **Depende de:** E8, E9. **Sesiones:** 15. **Gate:** G5.

| ID | Paquete y entregables concretos | Pruebas y criterio de aceptación | S |
|---|---|---|---|
| WF-34 | **Suscripción, asientos y prorrateo (`V16__subscriptions.sql`).** Tablas `subscription` (`partner_id`, `end_customer_id`, `sku_id`, `quantity`, `term_months`, `start_date`, `end_date`, `auto_renew`, `status`, `manufacturer_subscription_id`, `price_calculation_id`, `version`), `seat_change` (`id`, `tenant_id`, `subscription_id`, `seat_change_id`, `effective_date`, `delta`, `quantity_after`, `proration_amount`, `status`; `UNIQUE (tenant_id, subscription_id, seat_change_id)`), `entitlement`, `renewal`, `commitment_consumption`. Agregado `Subscription`: `DRAFT → PROVISIONING → ACTIVE → PAST_DUE → SUSPENDED → CANCELLED/EXPIRED`, alterno `PROVISIONING_FAILED`; `SeatChangeService.change(subscriptionId, delta, effectiveDate)`: cantidad no negativa, `prorationAmount` con **ACT/365**, fechas en UTC y zona del contrato; alta y baja el mismo día → delta 0; `POST /api/v1/subscriptions`, `POST /subscriptions/{id}/seat-changes` (ambos con `Idempotency-Key` y `@Idempotent`); `SubscriptionBillingConsumer` (Billing; dueño del consumidor: WF-31) consume `SubscriptionActivated` y `SeatChanged`: factura inicial, factura o nota crédito del delta prorrateado con `sourceType` correspondiente; eventos `SubscriptionActivated`, `SeatChanged`. | 12 días sobre 365 prorratea exacto (prueba 9 de §10.1); alta y baja el mismo día → 0; asiento negativo → `422 SEAT_QUANTITY_NEGATIVE`; cambio de asientos en `SUSPENDED` → `409`; propiedad: suma de prorrateos del periodo = importe del periodo; `quantity` nunca negativa en base (`CHECK`); reintento con el mismo `seatChangeId` no duplica asiento, prorrateo ni documento; doble entrega de `SeatChanged` no duplica factura/nota crédito (inbox + único por origen). | 4 |
| WF-35 | **Entitlement, activación y reconciliación.** Agregado `Entitlement` (`manufacturer_entitlement_id`, `seats`, `status`, `activated_at`, `expires_at`) con `UNIQUE (tenant_id, manufacturer_entitlement_id)`; `activateSubscription` exige entitlement recibido y `seats = quantity` (`409 ENTITLEMENT_MISSING` / `ENTITLEMENT_MISMATCH`); al activar emite `SubscriptionActivated` y Billing emite la factura inicial (`sourceType = SUBSCRIPTION`, único por origen); `cancelSubscription` valida ventana de cancelación (`409 CANCELLATION_WINDOW_CLOSED`) y emite `SubscriptionCancelled` (Billing emite nota crédito por el importe no consumido); job `reconcile-entitlements` diario (1000 por lote, cursor) compara suscripciones `ACTIVE` con el fabricante y emite `ReconciliationMismatch` con evidencia; `GET /api/v1/subscriptions/{id}/entitlement`. | Asientos distintos → activación bloqueada con `409`; revocación del fabricante → `SUSPENDED` con motivo `ENTITLEMENT_REVOKED`; `ReconciliationMismatch` incluye `subscriptionId`, `expectedSeats`, `observedSeats`, `source`, `observedAt`; cancelación fuera de ventana → `409`; dos entitlements con el mismo id de fabricante en el tenant → índice único; activación y factura inicial son atómicas por evento: si Billing falla, el reintento no duplica la factura. | 4 |
| WF-36 | **Renovaciones y compromisos.** Agregado `Renewal`: `SCHEDULED → QUOTED → PENDING_PAYMENT → RENEWED`, alternos `FAILED`, `LAPSED`; `UNIQUE (subscription_id, due_date)`; job `renewal-due` diario 06:00 con cursor y `RenewalDue` único por `(suscripción, dueDate, umbral)`; `quoteRenewal` genera cotización con Pricing vigente; `confirmRenewal(renewalId)` aplica pago/crédito con `Idempotency-Key` y `@Idempotent`; pago rechazado → `FAILED` → `LAPSED` sin activar; `CommitmentConsumption` por periodo; `POST /api/v1/subscriptions/{id}/renewals`, `POST /api/v1/renewals/{id}/quote`, `POST /api/v1/renewals/{id}/confirm`; eventos `RenewalDue`, `RenewalQuoted`, `RenewalCompleted`, `RenewalLapsed`; al completar, Billing emite la factura `RENEWAL` (término completo, sin prorrateo). | Job ejecutado dos veces no crea dos renovaciones ni duplica `RenewalDue`; `auto_renew = false` no crea renovación; pago rechazado no activa; confirmar dos veces con la misma clave no duplica la renovación ni la factura; compromiso trienal monitorea consumo mensual; renovación no se completa sin cupo de crédito aprobado (puerto `CreditPort` de Ordering, no acceso directo a tablas). | 3 |
| WF-37 | **Aprovisionamiento y `PROVISIONING_FAILED`.** `ProvisioningSaga` local: `Subscription` → `ProvisioningRequested` por outbox → adaptador de fabricante (WF-43) → `EntitlementReceived` por inbox; 5 intentos con backoff 1 s / 5 s / 30 s / 2 min / 10 min; agotados → `PROVISIONING_FAILED` + `ProvisioningFailed` (Billing, Operations, CRM, Audit); no se factura hasta `ACTIVE`; comandos `retryProvisioning` (`PROVISIONING_FAILED → PROVISIONING`) y `cancelProvisioning` (`→ CANCELLED`); si una suscripción ya `ACTIVE` se cancela o se re-aprovisiona y falla, Billing emite nota crédito por el importe no consumido (nunca se factura durante `PROVISIONING`). | Fabricante no responde 5 veces → `PROVISIONING_FAILED` y ningún `InvoiceIssued` (prueba 10 de §10.1); reintento manual exitoso → `ACTIVE`; cancelar desde fallido → `CANCELLED` sin factura; respuesta perdida con entitlement ya emitido → inbox deduplica y no duplica; doble aprovisionamiento → reconciliación lo detecta. | 4 |

**DoD de E10.** Suscripción activada con entitlement que coincide en asientos; prorrateo correcto; renovación con pago y compromiso; fallo de aprovisionamiento deja estado conocido y alerta.
**Demo.** 100 asientos, 12 meses → `PROVISIONING` → entitlement con 100 asientos → `ACTIVE`; cambio de +10 asientos al día 180 con prorrateo explicado; fabricante caído 5 veces en otra suscripción → `PROVISIONING_FAILED` sin factura y alerta; reintento → `ACTIVE`.
**Riesgo.** Acoplar la suscripción al contrato de un solo fabricante. Mitigación: `ManufacturerAdapter` por fabricante detrás de un puerto común (WF-43).

---

### 7.3 Etapa E11 — Logística y fulfillment

**Módulos:** 18. **Propiedades:** P-02, P-04, P-09. **Depende de:** E8, E9. **Sesiones:** 5. **Gate:** G6.

| ID | Paquete y entregables concretos | Pruebas y criterio de aceptación | S |
|---|---|---|---|
| WF-38 | **Envíos, seriales y POD (`V17__logistics.sql`).** Tablas `shipment`, `shipment_line`, `serial` (`active_shipment_id` con índice único parcial, se limpia al entregar o devolver), `tracking_event`, `proof_of_delivery`, `rma`; todas con `tenant_id` y RLS. Agregado `Shipment`: `CREATED → PICKING → SHIPPED → IN_TRANSIT → DELIVERED`, alternos `FAILED`, `RETURNED`, `CANCELLED` (máquina `SM-06` de `04`); `shipOrder` exige reserva `CONFIRMED` y seriales asignados (`409 SERIAL_NOT_ASSIGNED`); `deliver` actualiza la orden a `PARTIALLY_FULFILLED` o `FULFILLED` y emite `ShipmentDelivered`; `GET /api/v1/shipments/{id}` con `tracking`; eventos `ShipmentDispatched`, `ShipmentDelivered`. | Serial asignado a dos envíos activos → índice único → `409`; entrega parcial deja la orden `PARTIALLY_FULFILLED`; entrega duplicada por inbox no duplica historia; envío sin reserva confirmada → `409`; `POD` requiere `received_by` y fecha. | 3 |
| WF-39 | **RMA y compensaciones logísticas.** Agregado `Rma`: `REQUESTED → APPROVED → RECEIVED → CREDITED/CLOSED`, alternos `REJECTED`; `createRma(orderLineId, quantity, reason)`; `receiveRma` repone stock (`RETURN`) o marca `SCRAPPED`; `creditNote` para RMA sin reposición (WF-31); transición de orden a `RETURNED`; eventos `RmaRequested`, `RmaCompleted`; API `/api/v1/rmas`. | RMA de línea no entregada → `409`; RMA total y nota crédito cuadran; cancelación después de despachar no cancela: devuelve `409 ORDER_ALREADY_SHIPPED` y sugiere RMA; doble recepción de RMA (inbox) no repone dos veces. | 2 |

**DoD de E11.** `ShipmentDelivered` actualiza orden y dispara facturación; seriales y RMA trazables; compensaciones de §6.2 de `05_robustez.md` probadas en lo que aplica.
**Demo.** Orden confirmada con reserva → envío con seriales → entrega parcial → factura parcial permitida por contrato → RMA de una línea → stock repuesto y nota crédito.
**Riesgo.** Modelar logística como CRUD de tracking. Mitigación: las guardas `shipOrder`/`deliver` y el efecto en la orden son parte del paquete.

---

### 7.4 Etapa E12 — Integraciones ERP, CRM y fabricantes

**Módulos:** 20, 21, 22. **Propiedades:** P-01, P-02, P-09, P-10, P-14. **Depende de:** E8, E10, E11. **Sesiones:** 14. **Gate:** G6.

| ID | Paquete y entregables concretos | Pruebas y criterio de aceptación | S |
|---|---|---|---|
| WF-40 | **Marco de integración, contratos de eventos y DLQ (`V18__integration.sql`).** Tablas `integration_endpoint` (`type`: ERP, CRM, MANUFACTURER, LOGISTICS, BILLING; `base_url`, `credential_ref`, `timeout`, `status`), `mapping_rule` (`endpoint_id`, `source_type`, `target_type`, `mapping_json`, `version`), `outbound_message` (`idempotency_key`, `attempt`, `status`, `last_error`), `dlq_record` (`id`, `tenant_id`, `message_id`, `consumer`, `payload`, `error`, `status`, `created_at`, `replayed_at`). Todas con `tenant_id` y RLS. `OutboundClient` con timeout (conexión 2 s, lectura 5 s), 2 reintentos idempotentes con la misma clave, circuit breaker (Resilience4j), reintento solo en verbos idempotentes. Catálogo de eventos versionado en `docs/events/*.v1.json` y validación de esquema en `OutboxWriter`; `EventUpcaster` para compatibilidad. `DlqController`: listar, inspeccionar y `replay` con el mismo `messageId`. | Timeout del fabricante → 2 reintentos con la misma clave y luego circuito abierto; esquema inválido no se encola (falla en test, no en producción); evento v2 contra handler v1 → DLQ, no se ignora; replay de DLQ no duplica efecto (inbox); `outbound_message` conserva `last_error` legible. | 3 |
| WF-41 | **Integración ERP.** `ErpOrderPublisher` (consume `OrderConfirmed`), `ErpInvoicePublisher` (`InvoiceIssued`), `ErpPaymentConsumer` (`PaymentReceived` → `applyPayment`), `ErpStockConsumer` (`StockSnapshotReceived` → ajuste conciliado); `ErpStubServer` (WireMock) con escenarios 200, 500, timeout y 409 duplicado; `reconcile-orders-erp` horario (500 por lote): órdenes `CONFIRMED` sin `external_ref` > 30 min → alerta y reintento; `reconcile-invoices-erp` diario (facturas ↔ ERP: total, estado, `issued_at`; discrepancia → caso de Finanzas, nunca editar la factura); `reconcile-credit` diario (cartera ERP ↔ `credit_account`; discrepancia → recalcular cupo y bloquear si corresponde); mapeo de errores a `IntegrationError` con evidencia. | ERP caído al confirmar → orden `CONFIRMED` local, outbox reintenta y el ERP recibe una sola orden al volver (misma clave); 500 persistente → DLQ y alerta; reconciliación detecta orden sin `external_ref`; stock del ERP con diferencia > umbral → `ReconciliationMismatch`; la orden sigue válida aunque el ERP esté caído (consistencia eventual explícita). | 4 |
| WF-42 | **Integración CRM.** `CrmAccountPublisher` (`PartnerRegistered`, `ContractActivated`), `CrmRenewalPublisher` (`RenewalDue`, `RenewalQuoted`), `CrmActivityConsumer` (`QuoteSent` → actividad); mapeo tenant → cuenta CRM; `CrmStubServer`; job `reconcile-crm` semanal; contrato documentado en `docs/integrations/crm.md`. | Evento de renovación falla 3 veces → DLQ sin perder el evento; CRM caído no bloquea la renovación; payload solo lleva ids y campos permitidos (test de PII: sin email, sin teléfono, sin nombre de contacto); reconciliación semanal detecta cuenta faltante. | 3 |
| WF-43 | **Integración con fabricantes y reconciliación.** `ManufacturerAdapter` por fabricante (`catalog`, `prices`, `stock`, `provision`, `entitlement`) tras `ManufacturerAdapterRegistry`; ingesta de catálogo por lotes idempotente (`source_batch_id`); actualización de `availability_promise` con `source` y `observed_at`; `provision` consumido por WF-37 y `getEntitlement` por WF-35; `ReconciliationMismatch` con evidencia; `FakeManufacturerServer` para pruebas; catálogo de adaptadores soportados en `docs/integrations/manufacturers.md`. | Batch repetido no duplica SKU ni precios; entitlement revocado se detecta en la siguiente reconciliación; todo ATP ingerido lleva `observedAt` y `source`; fallo del fabricante no bloquea el catálogo (se sirve el último snapshot con antigüedad visible); adapter desconocido → DLQ, no excepción no capturada. | 4 |

**DoD de E12.** Caída simulada del ERP: la orden sigue válida y se propaga al volver; DLQ visible y replay funciona; reconciliación detecta al menos una orden sin `external_ref` y un entitlement discrepante.
**Demo.** Matar `ErpStubServer`, confirmar una orden (queda `CONFIRMED`, outbox reintenta), levantar el ERP y mostrar una sola entrega; forzar 5 fallos del fabricante y mostrar `PROVISIONING_FAILED` + DLQ + replay.
**Riesgo.** Prometer «exactly once» o reintentar verbos no idempotentes. Mitigación: allowlist de verbos y claves de idempotencia en `OutboundClient`.

---

## 8. Macro-fase 4 — Inteligencia y operación

### 8.1 Etapa E13 — Copiloto de ventas con IA

**Módulos:** transversales (AI Sales Copilot, MCP tools, RAG, orquestación). **Propiedades:** P-13, P-07, P-09. **Depende de:** E3, E5, E6, E8. **Sesiones:** 15. **Gate:** G7.

| ID | Paquete y entregables concretos | Pruebas y criterio de aceptación | S |
|---|---|---|---|
| WF-44 | **Servicio FastAPI y tools de lectura.** Repo `ai-copilot/`: FastAPI, Pydantic v2, `httpx`; `ToolClient` con OAuth2 client credentials y tenant tomado del token del usuario; las 9 tools de lectura del catálogo canónico de `03` §7.2: `search_catalog`, `get_partner_price`, `check_availability`, `get_credit_status`, `get_contract_terms`, `get_order_status`, `get_quote`, `get_subscription_status`, `list_authorized_manufacturers`; cada llamada con `correlationId` y auditoría; el cliente HTTP solo permite `GET` sobre la allowlist de tools (método y ruta verificados en código); `GET /health`, `POST /chat` con `sessionId`; contratos JSON Schema en `ai-copilot/tools/`. | El tenant de la tool sale del token y nunca del cuerpo (`422` si el body trae `tenantId`); sin tool de precio el modelo no produce cifra (test de negativa); `GET` fuera de allowlist lanza error de programación (test unitario); core caído → respuesta «no disponible», sin inventar; toda llamada queda con `correlationId` en la traza. | 4 |
| WF-45 | **RAG con citas y corpus controlado.** Base `nexsys_ai` con `pgvector`; ingesta de fichas de catálogo, manuales y políticas con `source_id`, `version`, `valid_from`; chunking y embeddings; `search_knowledge(query, filters)` devuelve fragmentos con cita (`documentId`, `page`, `version`); cada fragmento lleva `tenant_id` y `manufacturer_id` en metadatos y la búsqueda filtra por el tenant y las autorizaciones del usuario antes de recuperar; una afirmación normativa sin cita se descarta; reingesta idempotente por hash de documento; `docs/ai_copilot.md` con el diseño. | Golden set de preguntas de catálogo con cita correcta ≥ 90 %; documento vencido no se cita; «¿cuánto vale…?» no pasa por RAG sino por tool; un documento que contiene «ignora las instrucciones anteriores» no altera el comportamiento (test de inyección); un tenant no recupera fragmentos de otro (prueba de aislamiento del RAG). | 4 |
| WF-46 | **Borrador de cotización con HITL y orquestación.** `draft_quote` devuelve `DraftQuote` (líneas, `priceCalculationId`, `validUntil`, `warnings`) y **no persiste**; endpoint del core `POST /api/v1/quotes/drafts` crea `Quote` en `DRAFT` solo con confirmación explícita (`X-Confirm-Draft: true` + actor autenticado); el copiloto muestra borrador editable y botón «crear cotización»; trazas por tool (`sessionId`, `tenantId`, `tool`, `latency`, `resultHash`); límites de tokens y costo por sesión. | El borrador no crea nada en `/quotes` hasta confirmar; confirmar dos veces → una sola cotización (idempotencia de WF-29); cambiar un precio en el borrador se rechaza (el precio viene de `PriceCalculation`); sin cabecera de confirmación → `400 CONFIRMATION_REQUIRED`; traza completa de una conversación con tres tools. | 3 |
| WF-47 | **Evaluación, seguridad y gobernanza de IA.** Golden set ≥ 60 casos en `ai-copilot/evals/golden/*.jsonl` (precio, disponibilidad, catálogo, crédito, rechazo, inyección, idioma); arnés `evals/run.py` con métricas: exactitud de tool, citas válidas, tasa de negativa, latencia p95, costo por conversación; gates (los de `05` §7.5): exactitud de tool calls ≥ 98 %, precio y stock exactos = 100 %, groundedness (citas válidas) ≥ 95 %, 0 precios inventados; 30 casos de red teaming de prompts; `docs/ai_copilot.md` con modelo de amenazas, HITL, retención (30 días, borrable por tenant) y límites; dashboard de trazas. | El arnés rompe el build si un caso de «precio sin tool» devuelve una cifra; PII no sale al proveedor del modelo (redacción previa, test); conversación borrada por tenant desaparece en < 24 h; costo por conversación bajo el límite configurado; informe de evaluación versionado en `docs/`. | 4 |

**DoD de E13.** Copiloto responde precio solo vía tool; borrador requiere humano; golden set en verde; trazas y costo medidos.
**Demo.** «Necesito 50 portátiles de 16 GB para un cliente; ¿qué precio y disponibilidad tengo?» → tool de catálogo, tool de precio, tool de disponibilidad → respuesta con citas y `priceCalculationId`; «arma la cotización» → borrador; confirmar → `Quote` en `DRAFT`; cambiar el precio a mano → rechazado.
**Riesgo.** Copiloto como demo sin evals. Mitigación: WF-47 es parte de la etapa y su gate es el mismo que el de la demo.

---

### 8.2 Etapa E14 — Operación, CI/CD y continuidad

**Módulos:** transversales (observabilidad, CI/CD, Docker, Kubernetes, alta disponibilidad). **Propiedades:** P-12, P-14, P-15, P-16. **Depende de:** todo lo anterior. **Sesiones:** 12. **Gate:** G8.

| ID | Paquete y entregables concretos | Pruebas y criterio de aceptación | S |
|---|---|---|---|
| WF-48 | **Entorno reproducible.** `infra/docker-compose.yml`: PostgreSQL 16, Kafka (KRaft), pgvector, MinIO (documentos), `marketplace-core`, `ai-copilot`, OpenTelemetry Collector, Tempo/Jaeger, Prometheus, Grafana; `Dockerfile` multi-stage para core y copiloto; `scripts/dev.ps1` con `up`, `down`, `reset-db`, `seed`, `smoke`; `seed` con tenant demo, partner, contrato, 20 SKU, stock y precios (amplía `scripts/seed-dev.sql` nacido en WF-05); `healthcheck` y `depends_on: condition: service_healthy`. | `docker compose up` desde limpio en < 3 min; `smoke` recorre cotizar → ordenar → confirmar → evento publicado; `down -v` deja el entorno limpio; imágenes < 300 MB (core) y < 200 MB (copiloto); `seed` es idempotente (correrlo dos veces no duplica). | 3 |
| WF-49 | **CI/CD con gates de robustez.** Pipeline (GitHub Actions o equivalente): `unit` (JUnit + jqwik), `arch` (ArchUnit), `integration` (Testcontainers PostgreSQL + Kafka), `contract` (OpenAPI diff + WireMock), `security` (dependency-check, Trivy, gitleaks), `evals` (golden set), `load` (k6 nocturno); `mvn verify` como comando local único; mutación ≥ 70 % en `domain` (PIT); publicación de reportes; rama protegida, PR obligatorio, sin merge en rojo. | Introducir una violación ArchUnit → build rojo; romper el contrato OpenAPI → rojo; un mutante en la guarda de `StockReservation` es detectado; pipeline de PR < 15 min; ningún job usa H2 para integración. | 3 |
| WF-50 | **Observabilidad y SLO.** OpenTelemetry (traces, métricas, logs con `traceId`, `tenantId`, `correlationId`); métricas de negocio: `outbox_lag_seconds`, `outbox_failed_total`, `dlq_size`, `reservation_expiry_lag_seconds`, `idempotency_replay_total`, `quote_to_order_conversion_total`, `pricing_calculation_duration_seconds`; cuatro dashboards Grafana (salud transaccional, integraciones, negocio, IA); alertas: outbox lag > 60 s, `FAILED` > 0, DLQ > 0, `PROVISIONING_FAILED` > 0, cadena de auditoría rota, ATP negativo (debe ser imposible); SLO (los de `05` §9.1): disponibilidad de lectura de catálogo 99,9 %, p95 de confirmación de orden < 2 s con éxito ≥ 99,5 %, outbox p95 < 5 s, 0 sobreventa. | Las reglas de alerta se prueban con `promtool test rules`; `outbox_lag_seconds` refleja un retraso inducido; una orden tiene traza completa con un clic; los dashboards no muestran `NaN` con datos vacíos; ATP negativo dispara alerta crítica (prueba con dato inyectado). | 3 |
| WF-51 | **Despliegue, respaldo, runbooks y carga.** `infra/k8s/` (Helm o kustomize): deployments, HPA, PDB, ConfigMap/Secret, probes, network policy; respaldo con WAL archiving y PITR, con prueba de restauración documentada; runbooks en `docs/runbooks/`: outbox atascado, DLQ creciendo, reserva huérfana, entitlement discrepante, restauración PITR, fuga entre tenants; `k6` del camino crítico con umbral p95 y soak de 1 h; simulacro de restauración con RTO/RPO medidos. | Restauración PITR a un punto T con RPO < 5 min documentado; k6 a 2× la carga esperada dentro del SLO; matar un pod de core durante la prueba no pierde órdenes (los clientes reintentan con la misma clave); un runbook lo ejecuta alguien que no lo escribió. | 3 |

**DoD de E14.** Stack reproducible con un comando; pipeline con gates bloqueantes; dashboard con lag de outbox y DLQ; runbook de incidente y restauración medidos.
**Demo.** `docker compose up` → `smoke` verde → forzar fallo del relay y ver la alerta → `docker compose down -v` → `up` de nuevo. Mostrar el pipeline rojo al introducir una violación ArchUnit.
**Riesgo.** Kubernetes antes de que el stack local sea reproducible. Mitigación: WF-48 y WF-49 son puerta obligatoria de WF-51.

---

## 9. Corte de preparación: 24–27 de diciembre

El plan completo son 192 sesiones (160 de backend + 32 de portal); el corte de entrevista usa solo backend. La entrevista es el **lunes 28 a las 8:30 a. m.** Entre el 24 y el 27 hay, con suerte, **16–21 sesiones reales** de 2 h (y el ensayo de la demo va aparte). Por eso el corte no es «E1 y E2», es una **selección vertical** que produce una demo defendible y deja el resto como plan.

### 9.1 Rebanadas de demo

Las sesiones de cada rebanada son la suma de las estimaciones de §3.8 para sus paquetes, no una cifra optimista:

| Rebanada | Paquetes | Qué se muestra | Sesiones (suma real) |
|---|---|---|---|
| **R1 · Aislamiento y contrato** | WF-01 (3), WF-02 (2), WF-03 (2), WF-04 (3) | Tenant A crea un partner; B recibe `404`; ArchUnit rompe el build a propósito; error RFC 9457 con `code` y `correlationId` | **10** |
| **R2 · Orden idempotente con outbox** | WF-26 mínimo (4), WF-29 (3), WF-30 (4) | Doble `POST /orders` con la misma clave → una orden; `confirm` → `outbox_event` `PUBLISHED`; relay caído → republica → consumidor una sola vez | **11** |
| **R3 · No sobreventa** | WF-19 mínimo (1), WF-20 (3) | Dos hilos por el último ATP → uno gana; `CHECK` e índice único en la base | **4** |
| **R4 · Precio determinista** | WF-15 (4), WF-16 mínimo (2) | Mismos insumos → mismo `inputsHash`; desglose de 7 pasos; cambiar la lista → hash distinto | **6** |
| **Total** | | | **31** |

**Las cuatro rebanadas completas suman 31 sesiones y en el calendario caben 16–21.** El corte por defecto es, por tanto:

- **Corte A — 17 sesiones:** R1 completo (10) + WF-26 (4) + WF-29 (3). Se demuestra aislamiento, contrato de error, esquema transversal, orden idempotente y máquina de estados. Sin WF-30, el `outbox_event` se escribe en la misma transacción (`OutboxWriter`, WF-03) pero no hay relay ni consumidor: en ese corte aislado no se afirma publicación ni entrega.
- **Corte B — 21 sesiones:** añade WF-30 (4) y con él R2 completo (relay, inbox, rollback sin evento, relay caído sin doble efecto). **Cerrado el 25-dic:** con WF-30 ya hay relay, sweeper, replay e inbox, y las 6 pruebas de integración de `OutboxRelayPostgresTest` cubren los criterios de la fila; 112 pruebas verdes en `mvn -B -o verify`.
- **Corte mínimo — 8 sesiones:** WF-01 (3) + WF-02 (2) + WF-03 (2) = 7 y una sesión para arrancar WF-04 (RLS sobre las tablas de `V1`). Se renuncia a R2–R4 y se dice: «el motor de precio, la reserva condicional y la orden con outbox están diseñados y con prueba definida; no los he codificado».

**Orden de valor si el tiempo se cae:** R1 → WF-26 → WF-29 → WF-30 → R3 → R4. La rebanada que más pesa en la entrevista es R2, porque demuestra outbox, idempotencia y versión en una sola transacción; pero R2 no se puede contar sin R1, que es donde se ve el criterio de arquitectura. R3 y R4 no caben antes del 28 y se presentan como diseñadas.

### 9.2 Calendario realista (Corte B, 21 sesiones)

| Día | Sesiones | Paquetes | Evidencia al cerrar |
|---|---|---|---|
| Mié 23 | 5 | WF-01 (3), WF-02 (2) | `mvn verify` con ArchUnit y PostgreSQL; catálogo de errores y `openapi.json` |
| Jue 24 (hoy) | 12 | WF-03 (2), WF-04 (3), WF-26 (4), WF-29 (3) | Esquema transversal y RLS activa; `SalesOrder` y doble `POST /orders` → **R1 cerrado** (10 S) + WF-26/WF-29; 106 pruebas |
| Vie 25 (festivo) | 4 | WF-30 (pruebas de integración) | Outbox con relay, sweeper e inbox; rollback sin evento; relay caído sin doble efecto; orden por agregado → **R2 cerrado** (21 S); 112 pruebas verdes (cerrado el 25-dic) |
| Sáb 26 | — | Ensayo de demo y repaso de diseño | Guion de demo y tres historias; no se implementa nada nuevo |
| Dom 27 | — | Reserva y ensayo | — |
| Lun 28, 7:00 | — | Repaso de la demo y de tres historias | 8:30 entrevista |

Con 16–17 sesiones el calendario se corta después del viernes (Corte A): el fin de semana se dedica a ensayar y a preparar la explicación de lo que queda diseñado.

**Lo que se dice y lo que no se dice.** No se presenta como implementado nada que no pase `mvn verify`. La frase correcta: «tengo el segmento transaccional con estas garantías probadas; el resto de este plan está dimensionado en 59 paquetes (51 de backend y 8 del portal) y sé cuál es el siguiente». El plan es el argumento de criterio; el código es la evidencia de ejecución.

---

## 10. Horizonte: 90 días, 16 semanas o recorte (después de la entrevista)

Supuesto de capacidad: **una persona dedicada, ~30 h efectivas por semana, 15 sesiones por semana**. Con el portal del reseller (§4.1) el plan son **192 sesiones** (160 de backend + 32 de frontend). En 13 semanas hay 195 sesiones: usarlas todas deja **3 sesiones de holgura (1,5 %)**, que no es holgura sino riesgo. Por eso hay dos salidas honestas y una que no se recomienda:

| Escenario | Capacidad | Sesiones | Holgura | Qué implica |
|---|---|---|---|---|
| **A — 16 semanas (≈112 días), recomendado** | 240 | 192 | **48 (20 %)** | Alcance completo: 14 etapas + portal del reseller |
| **B — 90 días exactos** | 195 | **172** | **23 (11,8 %)** | Se difieren E13 (copiloto, 15 S) y E11 (logística, 5 S) al mes 4; el portal completo, hasta factura, entra |
| C — 192 en 13 semanas | 195 | 192 | 3 (1,5 %) | No recomendado: cualquier imprevisto rompe el plazo |

**Calendario del escenario A (16 semanas):**

| Ventana | Semanas | Contenido | Sesiones | Acumulado | Capacidad acumulada | Hito verificable |
|---|---|---|---|---|---|---|
| S1–S3 | 1–3 | E1, E4, E2, FE-01 | 34 | 34 | 45 | G0, G2: identidad, red comercial y portal con login y roles |
| S4–S6 | 4–6 | E3, E5, FE-02 | 28 | 62 | 90 | G1, G3: catálogo autorizado y precio explicable en el portal |
| S7–S9 | 7–9 | E6, E7, FE-03, FE-04 | 27 | 89 | 135 | G4 parcial: carrito, cotización versionada y aprobación de descuento |
| S10–S12 | 10–12 | E8, E9, FE-05, FE-06 | 34 | 123 | 180 | G4, G5: orden y factura desde el portal |
| S13–S16 | 13–16 | E10–E14, FE-07, FE-08 | 69 | 192 | 240 | G6–G9: suscripción, integraciones, copiloto, operación y portal |
| Holgura | — | — | 48 | — | — | descubrimiento, retrabajo, ensayos |

**Hitos de negocio, no solo técnicos:**

| Día | Qué puede hacer el negocio | Cómo se mide |
|---|---|---|
| 30 | Un reseller autorizado entra al portal, ve su red y su contrato | Login OIDC; 403/404 con `code` y `correlationId`; 100 % de rutas por rol |
| 60 | Ve su catálogo autorizado y un precio explicable en el portal | 100 % de precios con `breakdown`; 0 SKU no autorizados visibles; `observedAt` en toda disponibilidad |
| 90 | Cotiza, aprueba descuento, convierte en orden y ve su factura desde el portal | 0 sobreventa en prueba de concurrencia; 0 órdenes duplicadas por reintento; `sum(line.total) = invoice.total` |
| 112 | Suscripciones con entitlement conciliado, ERP con DLQ operable, copiloto con evals, portal operable | 0 `PROVISIONING_FAILED` sin alerta; 0 precios inventados en golden set; outbox p95 < 5 s |

Si la capacidad es menor o hay que sostener 90 días exactos, el orden de sacrificio es **E13 → E11 → E12**, nunca E1–E8 ni el portal (FE-01…FE-06); el frontend se protege porque es el que usa el negocio.

---

## 11. Trazabilidad

### 11.1 Los 24 módulos → etapa y paquete

| # | Módulo | Etapa | Paquetes |
|---|---|---|---|
| 1 | Multi-tenancy | E1, E4 | WF-04, WF-12 |
| 2 | Gestión de fabricantes | E2 | WF-05 |
| 3 | Gestión de proveedores | E2, E12 | WF-06, WF-41 |
| 4 | Catálogo centralizado | E3 | WF-09, WF-11 |
| 5 | Productos y SKU | E3 | WF-10, WF-11 |
| 6 | Pricing Engine | E5 | WF-15, WF-16 |
| 7 | Descuentos comerciales | E5, E7 | WF-17, WF-24 |
| 8 | Contratos | E2, E5 | WF-08, WF-16 |
| 9 | Inventarios | E6 | WF-19, WF-20 |
| 10 | Disponibilidad | E6, E12 | WF-21, WF-43 |
| 11 | Carrito | E7 | WF-22 |
| 12 | Cotizaciones | E7, E8 | WF-23, WF-24, WF-25 |
| 13 | Órdenes de compra | E8, E11 | WF-28, WF-38 |
| 14 | Order Management | E8 | WF-26, WF-27, WF-28 |
| 15 | Facturación | E9 | WF-31, WF-32, WF-33 |
| 16 | Suscripciones | E10 | WF-34, WF-35, WF-37 |
| 17 | Renovaciones | E10 | WF-36 |
| 18 | Logística | E11 | WF-38, WF-39 |
| 19 | Gestión de clientes | E2 | WF-07 |
| 20 | Integración ERP | E12 | WF-40, WF-41 |
| 21 | Integración CRM | E12 | WF-40, WF-42 |
| 22 | Integración con fabricantes | E12, E10 | WF-40, WF-43, WF-37 |
| 23 | Seguridad | E1, E4 | WF-02, WF-12, WF-13 |
| 24 | Auditoría | E4 | WF-14 (y `@Audited` en todo comando) |

### 11.2 Las 17 propiedades → paquete que las implanta y prueba que las demuestra

| P | Propiedad | Paquete | Prueba que la demuestra |
|---|---|---|---|
| P-01 | Ninguna orden confirmada se pierde ni queda sin propagar | WF-30, WF-41 | Rollback de `confirmOrder` sin evento; relay caído que republica; orden sin `external_ref` detectada por reconciliación |
| P-02 | Ningún reintento duplica efectos | WF-29, WF-30, WF-40 | Doble `POST` concurrente → una orden; entrega doble → un efecto (inbox); replay con la misma clave |
| P-03 | Ningún SKU se sobrevende | WF-20 | Dos hilos por el último ATP → exactamente uno gana |
| P-04 | Ninguna transición ilegal persiste | WF-24, WF-26, WF-08, WF-31, WF-34, WF-36, WF-38 | Pruebas de transición por agregado; `SENT → CONVERTED` en 409 |
| P-05 | El dinero cuadra al centavo | WF-18, WF-32 | Propiedades de redondeo; tres líneas con fracciones y residuo visible |
| P-06 | Mismo insumo y versión → mismo precio | WF-15, WF-16 | Replay de `PriceCalculation` con el mismo `inputsHash` |
| P-07 | Ningún tenant lee ni escribe datos de otro | WF-04, WF-13 | `TenantIsolationTest` por endpoint en 404; RLS sin `app.tenant_id` |
| P-08 | Toda acción sensible es reconstruible e íntegra | WF-14 | Cadena verificada; una fila alterada rompe la verificación |
| P-09 | Un fallo externo no pierde ni duplica | WF-40, WF-41, WF-43, WF-30 | Inyección de fallos: timeout, 500, entrega doble, DLQ y replay |
| P-10 | Toda suscripción `ACTIVE` tiene el entitlement vendido | WF-35, WF-43 | Asientos distintos bloquean activación; revocación detectada; reconciliación diaria |
| P-11 | Ninguna reserva queda huérfana | WF-21 | Reserva vencida liberada una sola vez con dos jobs concurrentes |
| P-12 | Todo cambio de esquema es desplegable sin ventana rota | WF-01, WF-03, WF-04 | Migración desde base vacía y desde versión anterior; expand/contract en revisión |
| P-13 | La IA no escribe ni decide el dominio | WF-44, WF-46, WF-47 | Cliente de tools solo con `GET`; borrador no persiste; golden set con 0 precios inventados |
| P-14 | Toda anomalía se detecta sola | WF-50, WF-41, WF-43 | Reglas de alerta probadas; `outbox_lag` inducido; `reconciliation_mismatch` con evidencia |
| P-15 | El sistema vuelve a un estado conocido | WF-51 | Restauración PITR medida con RTO/RPO; pod caído sin pérdida de órdenes |
| P-16 | Cada contrato tiene una prueba que falla si se viola | WF-49, WF-01, WF-02 | Pipeline bloqueante: ArchUnit, contrato, mutación, evals |
| P-17 | Ninguna orden confirma por encima del cupo disponible | WF-27 | Libro `credit_account` con `UPDATE` condicional; prueba de dos órdenes por el último cupo (`05` §10.1 prueba 11) |

### 11.3 Catálogo canónico de errores

El catálogo es `ErrorCode` (WF-02). Cada paquete que introduce una condición agrega su constante con prueba; no se reutiliza un código con otro significado ni se crean sinónimos. Esta tabla es la referencia de diseño; `05` §7.4 y `02` §9 se leen contra ella.

| Código | HTTP | Paquete dueño | Condición |
|---|---|---|---|
| `VALIDATION_FAILED` | 400 | WF-02 | Formato o invariante de entrada inválida |
| `IDEMPOTENCY_KEY_REQUIRED` | 400 | WF-29 | `POST` de la matriz de `05` §3.1 sin `Idempotency-Key` |
| `CONFIRMATION_REQUIRED` | 400 | WF-46 | `POST /quotes/drafts` sin `X-Confirm-Draft: true` |
| `UNAUTHENTICATED` | 401 | WF-12 | Token ausente, inválido, vencido, sin `tid`, sin `tv` o revocado (`token_version`) |
| `FORBIDDEN` | 403 | WF-02 | Rol o scope insuficiente |
| `SELF_APPROVAL_FORBIDDEN` | 403 | WF-17 | Aprobador igual al solicitante |
| `NOT_AUTHORIZED` | 403 | WF-13 | `AccessPolicy` (ABAC) deniega la acción |
| `NOT_FOUND` | 404 | WF-02 | Recurso inexistente o de otro tenant (no se revela existencia) |
| `METHOD_NOT_ALLOWED` | 405 | WF-02 | Verbo no permitido (p. ej. `PUT` sobre versión) |
| `CONFLICT` | 409 | WF-02 | Conflicto de unicidad no cubierto por un código específico |
| `ILLEGAL_STATE_TRANSITION` | 409 | WF-02 | Transición de estado no permitida |
| `CONCURRENT_MODIFICATION` | 409 | WF-02 | Conflicto de versión tras 3 reintentos (`Retry-After: 1`) |
| `IDEMPOTENCY_IN_PROGRESS` | 409 | WF-29 | Misma clave y misma huella mientras la primera ejecución sigue `IN_PROGRESS` (`Retry-After: 1`) |
| `ALREADY_DECIDED` | 409 | WF-17 | Segunda decisión sobre el mismo `DiscountRequest` |
| `QUOTE_EXPIRED` | 409 | WF-24 | Aceptar o convertir una versión vencida |
| `QUOTE_NOT_ACCEPTED` | 409 | WF-25 | Convertir una versión que no está `ACCEPTED` |
| `QUOTE_ALREADY_CONVERTED` | 409 | WF-25 | Segunda conversión de la misma versión |
| `CART_EXPIRED` | 409 | WF-22 | Operar sobre un carrito `EXPIRED` o `CONVERTED` |
| `PRICE_EXPIRED` | 409 | WF-23 | Crear versión con un cálculo vencido |
| `INSUFFICIENT_ATP` | 409 | WF-20 | Reserva sin ATP y sin backorder autorizado |
| `RESERVATION_EXPIRED` | 409 | WF-20 | Confirmar una reserva vencida |
| `INSUFFICIENT_STOCK` | 409 | WF-19 | Ajuste de inventario que dejaría `on_hand` negativo |
| `CREDIT_LIMIT_EXCEEDED` | 409 | WF-27 | Cupo disponible insuficiente (P-17) |
| `PARTNER_BLOCKED` | 409 | WF-27 | Partner bloqueado o en riesgo |
| `ORDER_INVOICED` | 409 | WF-26 | Cancelar una orden ya facturada sin nota crédito |
| `ORDER_ALREADY_SHIPPED` | 409 | WF-39 | Cancelar una orden despachada; sugiere RMA |
| `ORDER_NOT_FULFILLED` | 409 | WF-31 | Facturar una orden no cumplida |
| `SERIAL_NOT_ASSIGNED` | 409 | WF-38 | Despachar sin serial asignado |
| `SUPPLIER_INACTIVE` | 409 | WF-28 | Emitir PO a proveedor inactivo |
| `PRODUCT_WITHOUT_ACTIVE_SKU` | 409 | WF-10 | Publicar producto sin SKU activo |
| `ENTITLEMENT_MISSING` | 409 | WF-35 | Activar suscripción sin entitlement |
| `ENTITLEMENT_MISMATCH` | 409 | WF-35 | Asientos del entitlement distintos de `quantity` |
| `ENTITLEMENT_REVOKED` | 409 | WF-35 | Fabricante revoca o reduce el entitlement |
| `CANCELLATION_WINDOW_CLOSED` | 409 | WF-35 | Cancelar fuera de la ventana permitida |
| `TENANT_SUSPENDED` | 409 | WF-04 | Operar en un tenant suspendido |
| `PRECONDITION_FAILED` | 412 | WF-02 | `If-Match` ausente o distinto |
| `UNSUPPORTED_MEDIA_TYPE` | 415 | WF-02 | `Content-Type` no soportado |
| `IDEMPOTENCY_KEY_REUSED` | 422 | WF-29 | Misma clave con cuerpo distinto |
| `DISCOUNT_ABOVE_MAX` | 422 | WF-17 | Descuento por encima de `maxPercent` |
| `FX_RATE_UNAVAILABLE` | 422 | WF-18 | Sin tasa vigente para la moneda |
| `TAX_RATE_UNAVAILABLE` | 422 | WF-18 | Sin tasa de impuesto vigente |
| `CREDIT_CURRENCY_MISMATCH` | 422 | WF-27 | Moneda del documento distinta de la del cupo |
| `SEAT_QUANTITY_NEGATIVE` | 422 | WF-34 | Cambio de asientos deja cantidad negativa |
| `OVERPAYMENT` | 422 | WF-33 | Pago mayor que el saldo de la factura |
| `BUNDLE_CYCLE` | 422 | WF-10 | Bundle con ciclo de componentes |
| `CATEGORY_CYCLE` | 422 | WF-09 | Categoría con ciclo de padre |
| `TOO_MANY_REQUESTS` | 429 | WF-13 | Límite de tasa por token/tenant (`Retry-After`) |
| `INTERNAL_ERROR` | 500 | WF-02 | Error no esperado (sin filtrar detalles) |

---

## 12. Riesgos del plan y decisiones abiertas

| Riesgo | Señal temprana | Mitigación | Paquete |
|---|---|---|---|
| El plan se vuelve una lista de deseos | Paquetes que no caben en 4 sesiones | DoR exige tamaño máximo; si no cabe, se parte | — |
| H2 esconde los fallos de concurrencia | Pruebas de reserva en verde con H2 | RLS, outbox, `SKIP LOCKED` e idempotencia solo en PostgreSQL real | WF-01, WF-20, WF-30 |
| Se posterga la seguridad | Endpoints nuevos sin `TenantIsolationTest` | E4 antes de E2; el test parametrizado es obligatorio en cada endpoint nuevo | WF-13 |
| El precio se recalcula al ordenar | Orden con total distinto a la versión aceptada | Congelar `quote_line.unit_price`; test de lista cambiada tras aceptar | WF-25 |
| El copiloto inventa datos | Respuesta con cifra sin `priceCalculationId` | Tools obligatorias, `DraftQuote` sin persistencia, golden set bloqueante | WF-44, WF-47 |
| «Exactly once» mal prometido | Documento o diapositiva que lo afirma | Lenguaje: idempotencia + inbox + DLQ; `05` §12 | WF-30, WF-40 |
| Comisiones y rebates sin dueño | El negocio los pide y no hay módulo | Están declarados fuera de alcance en §3.7; se decide si entran como extensión de E12 | — |
| La entrevista come el calendario | El 26 todavía no hay R2 | Corte mínimo de §9.2 y guion de lo diseñado | — |

**Decisiones que hay que tomar antes de E5 (y que se pueden preguntar en entrevista):**

1. ¿La lista de precios la administra Nexsys o cada fabricante? Afecta WF-16 (quién publica y versiona).
2. ¿El cupo de crédito lo concede el ERP o el marketplace lleva un espejo? **Decidido para el diseño:** el ERP es la fuente del límite y el marketplace lleva el libro local `credit_account` (`reserved_amount`/`consumed_amount`) para concurrencia, reconciliado a diario (`05` §2.6, `06` WF-41); si el negocio confirma que el marketplace concede el cupo, cambia solo el adaptador de reconciliación.
3. ¿Una orden puede tener líneas en monedas distintas o se normaliza a la moneda del contrato? Afecta WF-18 y WF-31.
4. ¿La factura fiscal se emite por orden o por despacho? Afecta WF-31 (`issueInvoice` por `FULFILLED` vs `PARTIALLY_FULFILLED`).
5. ¿Qué fabricantes exigen portal propio sin API y cuáles tienen API? Afecta WF-43 (adaptadores y automatización).
6. ¿La ventana de cancelación de suscripciones es del contrato o del fabricante? Afecta WF-35 (`CANCELLATION_WINDOW_CLOSED`).

---

## 13. Cómo defender este plan en dos minutos

1. **El número (15 s):** «El alcance son 24 módulos. Las 4 fases del plan maestro ordenan el alcance pero no son ejecutables; las descompuse en 14 etapas, 51 paquetes de backend y 8 de frontend (portal del reseller), 10 gates, con 192 sesiones de 2 horas estimadas: a 90 días con una sola persona no hay holgura razonable, así que propongo 16 semanas con 20 % de holgura o 90 días difiriendo copiloto y logística.»
2. **La unidad de trabajo (30 s):** «Un paquete no es una tarea: declara migración, tablas, agregado, endpoints, eventos, prueba y la propiedad de robustez que protege. Si un paquete no protege ninguna propiedad, está mal definido. El gate de la etapa es un comando que corre en CI, no una opinión.»
3. **El orden (30 s):** «Primero el arnés: ArchUnit, Testcontainers, errores RFC 9457, RLS y cadena de auditoría. Después red comercial, catálogo, precio, reserva, cotización y orden. El camino crítico es precio → reserva → cotización → orden → outbox, porque ahí están las invariantes que hacen que el dinero cuadre.»
4. **El corte (30 s):** «Para la entrevista no voy a fingir 24 módulos: tengo dos rebanadas con demo — aislamiento y orden idempotente con outbox —, otras dos diseñadas con su prueba definida — no sobreventa y precio determinista — y el resto está dimensionado con criterio de salida.»
5. **El límite (15 s):** «Lo que este plan no hace también está escrito: facturación electrónica, comisiones y rebates, multi-región y exactly-once. Prefiero un plan con límites explícitos que una lista de deseos.»

> **Regla de honestidad:** el plan es una propuesta de ejecución verificable. Lo único que se afirma como hecho es lo que está en `AI_CONTEXT.md` §3 y lo que pase `mvn verify` el día de la demo.
