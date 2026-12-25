# Auditoría de coherencia de análisis y diseño — 24-dic-2026

Revisión de `docs/00`–`docs/06` contra sí mismos y contra el estado real de `marketplace-core/` y `docs/api/openapi.json`. El objetivo es responder una sola pregunta: ¿el diseño está coherente y listo para comenzar la implementación?

## 1. Veredicto

**El diseño es coherente en su núcleo y sirve como base de implementación, pero no está listo para arrancar sin corregir antes 12 hallazgos.** Ninguno exige rediseñar la arquitectura: 8 son correcciones documentales de una línea, 3 son decisiones de diseño que ya están implícitas en el código o en otro documento y hay que hacer explícitas, y 1 es una contradicción de esquema que afectaría directamente a WF-27.

Lo verificado sin hallazgos: los 24 módulos, 14 etapas, 51 paquetes, 9 gates y 160 sesiones cierran aritméticamente; los 51 WF existen como fila y se referencian; los estados de las 7 máquinas coinciden con `02` §7; los números únicos (SLO 2 s, gates de IA 98/100/95, RTO 2 h / RPO 5 min, 17 propiedades) son iguales en 03, 05 y 06; todos los eventos usados en 06 existen en el catálogo de `02` §8 (71 eventos); el código y los documentos coinciden en migraciones, operaciones OpenAPI y contexto de pruebas.

## 2. Evidencia ejecutada en esta revisión

| Comprobación | Resultado |
|---|---|
| `mvn -B -o test` con `NEXSYS_TEST_DB_URL` (PostgreSQL 18 local, puerto 55432) | **106 pruebas, 0 fallos, 0 errores, 0 omitidas; BUILD SUCCESS** |
| `python scripts\build_docs.py` | Genera los 5 HTML sin avisos; `04_diagramas_uml.html` con hash idéntico antes y después (idempotente) |
| `docs/api/openapi.json` | 7 operaciones: `createTenant`, `getTenant`, `createOrder`, `getOrder`, `confirmOrder`, `cancelOrder`, `replayOutboxEvent` |
| Migraciones presentes | `V1`, `V2`, `V3`, `V14`, `V14_1` (coincide con `02` §13) |
| Paquetes con código | 8: `audit`, `catalog`, `integration`, `network`, `ordering`, `pricing`, `shared`, `tenancy` |
| Trazabilidad 24 módulos → etapa → WF | 24/24 en `06` §11.1 |
| Aritmética de sesiones | E1–E14 = 160; paquetes por etapa = sesiones de la etapa; rebanadas 10+11+4+6 = 31; Corte A 17; Corte B 21; mínimo 8 |

## 3. Hallazgos que condicionan el inicio (12)

### Decisiones de diseño a cerrar (4)

**D-01 · `OrderPlaced` se emite al crear el `DRAFT`, pero 03 §5.1 paso 7 lo sitúa al confirmar.**
- Código: `ordering/app/OrderService.java` (`create`) hace `outboxWriter.append(..., "OrderPlaced", ...)` al guardar la orden en `DRAFT`.
- Documentos: `03` §5.1 paso 7 dice «Confirmar orden → escribe `OrderPlaced` + `OutboxEvent` en la misma transacción». `02` §8 da como consumidores de `OrderPlaced` a ERP, CRM, Inventory, Billing y Audit, que reaccionarían a una orden no confirmada.
- Corrección: decidir el contrato. Opción recomendada: renombrar el evento de creación a `OrderDraftCreated` (o `OrderSubmitted`) y reservar `OrderPlaced` para `submit`/`confirm`; actualizar `02` §4.8/§8, `03` §5.1, `06` WF-26 y la prueba correspondiente. Si se mantiene el comportamiento actual, hay que quitar Inventory y Billing de los consumidores de `OrderPlaced`.

**D-02 · `PaymentReceived` tiene dos productores.**
- `02` §8: productor `Integration (ERP)`. `02` §4.9: aparece como evento de `Invoice` (Billing). `06` WF-33 (Billing) lo lista entre sus eventos; `06` WF-41 tiene `ErpPaymentConsumer` que consume `PaymentReceived` → `applyPayment`.
- Corrección: productor único `Integration (ERP)`; Billing/Ordering/CRM/Audit como consumidores. Quitar `PaymentReceived` de la lista de eventos de WF-33. Si Billing necesita un hecho posterior, llamarlo distinto (p. ej. `InvoicePaymentApplied`).

**D-03 · `BackorderService` (Inventory) mueve la `SalesOrder` a `ALLOCATED`.**
- `06` WF-21 y WF-28 dicen que `BackorderService.resolve(orderId)` reserva, confirma y mueve la orden `BACKORDER → ALLOCATED`. `02` §4.6 lo repite. Eso viola la regla de propiedad de `05` §2.1 («cada agregado se modifica solo a través de su servicio de dominio») y `04` §4.2 (los contextos de soporte no llaman hacia arriba).
- Corrección: la transición la hace Ordering al consumir `InventoryReserved`/evento de asignación, o a través de un puerto público de Ordering invocado por la saga. Ajustar `02` §4.6, `06` WF-21/WF-28 y las notas de `04` CD-05/CD-07.

**D-04 · `price_rule` no tiene ámbito y `PriceList` no distingue nivel ni lista pública.**
- `05` §4.2 paso 1 exige «lista de contrato → lista por tier → lista pública», y paso 3 desempata por «especificidad SKU > producto > categoría > fabricante».
- `02` §4.5 y `06` WF-15/WF-16 definen `PriceList` sin `partnerTier`/`isPublic` y `PriceRule` sin `scope`/`scopeRef`; solo `conditionsJson`, sin esquema declarado (el JSON Schema por tipo solo está para `contract_rule` en WF-08).
- Corrección: añadir campos (o contrato JSON Schema explícito) antes de E5. No bloquea E2.

### Contratos y esquema que faltan en `02` (4)

**D-05 · El libro de cupo `credit_account` no está en `02`.**
- `05` §2.6, P-17, `06` WF-27 y `AI_CONTEXT` dan por modelados `credit_account` (`limit_amount`, `reserved_amount`, `consumed_amount`, `version`), la vista `credit_exposure` y el libro `reserve/consume/release`.
- `02` §4.2 `CreditAccount` solo tiene `limitAmount` y `consumedAmount` (sin `reservedAmount`); `02` §6 no lista `credit_account` ni `credit_exposure`; `02` §4.8 solo lo menciona en prosa.
- Corrección: actualizar `02` §4.2 (añadir `reservedAmount`) y `02` §6 (tabla `credit_account` con `UNIQUE (tenant_id, partner_id, currency)` y vista `credit_exposure`). Es el hallazgo con más probabilidad de convertirse en retrabajo de WF-27.

**D-06 · Columnas y restricciones que usan `05`/`06` y que `02` §6 no recoge.**
- `stock_reservation.order_line_id` y el índice único parcial `(order_line_id) WHERE status IN ('HELD','CONFIRMED')` (`05` §2.3/§3.2, WF-19/WF-20). `02` §6 lista `stock_reservation` con `order_id` y «índice por order/status»; la entidad de §4.6 sí tiene `orderLineId`.
- `serial.active_shipment_id` con índice único parcial (`05` §3.2, WF-38); no existe en `02` §4.11 ni en §6.
- `renewal UNIQUE (subscription_id, due_date)` (`05` §3.2, WF-36); no está en `02` §6.
- Tabla `payment_allocation` y `UNIQUE (tenant_id, payment_reference)` (`05` §3.2, WF-33): la tabla no está en `02` §6 (solo la entidad en §4.9).
- Tabla `quote_transition` (mencionada en `02` §4.7 y WF-23): no está en `02` §6.
- Corrección: incorporar a `02` §6 (o remitir explícitamente a `05` §3.2). Afecta a las migraciones de E6/E8/E10/E11/E9.

**D-07 · La cadena de auditoría no está en el modelo `AuditEvent` de `02` §4.13.**
- La fórmula de `05` §7.3 y WF-03/WF-14 requieren `sequence`, `hash`, `previous_hash`, `before_hash`, `after_hash` y la tabla `audit_chain_head`. `02` §4.13 solo lista `beforeJson`, `afterJson`, `ip`, `correlationId`, `occurredAt`.
- Corrección: añadir los campos al agregado en `02` §4.13 y la tabla `audit_chain_head` en §6.

**D-08 · Falta `IDEMPOTENCY_IN_PROGRESS` en el catálogo canónico de errores.**
- `06` §11.3 tiene 46 filas y no incluye el `409 IDEMPOTENCY_IN_PROGRESS` (con `Retry-After: 1`), que sí está en la semilla de WF-02, en `05` §3.1, en WF-29 y en `ErrorCode` del código.
- Corrección: añadir la fila (el catálogo queda en 47 códigos).

### Plan, DoR y secuencia (3)

**D-09 · El DoR exige un `seed` que no se construye hasta WF-48 (E14).**
- `06` §3.1 (4) exige «datos de demo (tenant, partner, contrato, SKU) en el `seed`». El único `seed` del plan está en WF-48 (`scripts/dev.ps1`, `docker compose`), y hoy no existe ningún script de seed en el repositorio.
- Corrección: adelantar un seed mínimo a E1/E2 (un guion pequeño) o cambiar el DoR a «fixtures de prueba del paquete». Si no, los paquetes de E2 en adelante no cumplen su propia definición de listo.

**D-10 · `@Audited` y `403 NOT_AUTHORIZED` se exigen en E2/E3, pero el aspecto y la política viven en E4.**
- WF-05 (E2) pide `@Audited` en sus tres comandos y `403 NOT_AUTHORIZED`; WF-06/07/08 heredan la convención. `@Audited`/`AuditAspect` se entregan en WF-14 y `AccessPolicy`/`NOT_AUTHORIZED` en WF-13, ambos en E4, después de E2/E3. El DoD de E4 dice «`@Audited` en todos los comandos de E2 y E3», lo que confirma que es un retrofit.
- Corrección: decidir una de dos: (a) ejecutar E4 antes de E2 (E4 depende solo de E1; no cambia sesiones), o (b) declarar que E2/E3 nacen sin `@Audited` ni `NOT_AUTHORIZED` y que se aplican en E4, y quitar esas exigencias de las pruebas de aceptación de WF-05…WF-11. En la opción (b), `NOT_AUTHORIZED` no puede tener dueño WF-13 si WF-05 ya lo usa.

**D-11 · Ningún paquete implementa `ETag`/`If-Match`/412.**
- `05` §2.2 exige `ETag` y `If-Match` obligatorio en `PATCH`/`PUT` → `412 PRECONDITION_FAILED`. El catálogo asigna el código a WF-02 (solo el enum) y ningún WF del plan construye el contrato de versión HTTP.
- Corrección: asignarlo a WF-29 (filtro/edge) o a WF-13, con prueba en el DoD.

## 4. Hallazgos menores (15)

| # | Dónde | Qué |
|---|---|---|
| m-01 | `04` §8 | Dice «10 existen como código»; su propia lista suma 8 (los 8 paquetes reales). Además dice que `integration` solo tiene `domain/infra`, cuando tiene `api`, `app`, `domain` e `infra`; y da `SalesOrderLine` y `OrderFulfillment` como «diseñados», pero existen en el código (con `OrderStatusHistory`). |
| m-02 | `00` §6 | Las viñetas de Fase 2 incluyen «Reglas de crédito y cupo» (sin módulo numerado) y no nombran Disponibilidad; Fase 3 añade «Portales/API de aprovisionamiento» y «Conciliación y cartera» más allá de los 7 módulos 15,16,17,18,20,21,22. La autoridad es `02` §3 / `06` §11.1. |
| m-03 | `02` §4.8 y §6 | `SalesOrder` no lista `quoteVersionId` (sí está en §6, WF-26 y V14); `sales_order_line` en §6 no lista `status`. |
| m-04 | `02` §9 | La respuesta paginada se describe como `content/page/size/total`; `PageResponse` del código devuelve `content, page, size, totalElements, totalPages, first, last`. |
| m-05 | `02` §13 | «V4–V13 reservadas para E2–E8» quedó obsoleto: la secuencia vigente es V4–V18 (V14 existe; V15–V18 son E9–E12). |
| m-06 | `02` §13 | «98 de los cortes A/B y 8 unitarias nuevas de WF-30»: 98 es el Corte A; el Corte B equivale a 106 (98 + 8). |
| m-07 | `05` §5.3 | La tabla de jobs omite `expire-carts` (WF-22), `reconcile-stock` (WF-21), `reconcile-credit` (WF-27/41) y `reconcile-invoices-erp` (WF-41) que sí están en `06`. |
| m-08 | `03` §5.1 y §5.3 | Paso 9: el ERP «responde `OrderConfirmed` o rechazo», pero `OrderConfirmed` lo produce Ordering. §5.3 da `InvoiceIssued` como «Billing / ERP» cuando el productor canónico es Billing. |
| m-09 | `06` §13 | El guion de dos minutos dice «tengo cuatro rebanadas con demo», pero §9.1 dice que R3 y R4 no caben antes del 28 y se presentan como diseñadas. Debe decir «dos con demo y dos diseñadas». |
| m-10 | `04` §6.1 y §6.5 | SM-01 no lista `QuoteRejected` (está en `02` §8); SM-05 solo lista `InvoiceIssued` y omite `InvoiceOverdue`, `CreditNoteIssued` y `PaymentReceived`. |
| m-11 | `03` §3.2 | El diagrama C4 de contenedores dibuja 9 chips de módulo y omite `logistics`, `integration`, `audit` e `identity` (identity va dentro de `platform`). Si es simplificación deliberada, decirlo en la nota al pie. |
| m-12 | `03` §10.6 | E13 habla de «las 9 tools de lectura»; el catálogo de §7.2 tiene 10 de lectura (las 9 de WF-44 más `search_knowledge`) y `draft_quote`. |
| m-13 | `05` §7.4 | «paginación por cursor» para toda la API; `02` §9 distingue offset para listados de negocio y cursor para append-only/alto volumen. |
| m-14 | `06` WF-31/34/35 | Tres paquetes describen el mismo consumidor de facturación de suscripciones (`SubscriptionBillingConsumer` / `issueSubscriptionInvoice` / «Billing emite la factura inicial»). Definir un solo dueño del consumidor. |
| m-15 | `02` §9 | Sigue anunciando `GET /tenants` (listado), retirado en el código pendiente de WF-12. Anotar «vuelve en WF-12» o quitarlo de la superficie actual. |

## 5. Lo que ya está coherente (no requiere cambios)

- **Alcance y plan:** 24 módulos, 4 macro-fases, 14 etapas, 51 WF, 9 gates, 160 sesiones; el mapeo módulo → etapa → WF cierra 24/24 y no hay WF huérfano ni sesión sin paquete.
- **Estados:** `SalesOrder` (12), `Subscription` (8, incluido `PROVISIONING_FAILED`), `Renewal`, `Invoice`, `Shipment`, `StockReservation`, `QuoteVersion`, `Contract`, `Cart`, `DiscountRequest`, `Rma` coinciden entre `02` §7 y `04` SM.
- **Eventos:** los 71 del catálogo de `02` §8 cubren todos los que usan `03`, `04`, `05` y `06`; los dos nombres prohibidos (`ShipmentShipped`, `RmaCreated`) aparecen solo como advertencia.
- **Errores:** todos los códigos citados en los documentos existen en `06` §11.3 salvo `IDEMPOTENCY_IN_PROGRESS` (D-08); los 18 del enum `ErrorCode` son consistentes con la semilla de WF-02.
- **Números únicos:** SLO de confirmación p95 < 2 s, éxito ≥ 99,5 %, catálogo 99,9 %, outbox p95 < 5 s, gates de IA 98/100/95 y 0 precios inventados, RTO ≤ 2 h / RPO ≤ 5 min, 17 propiedades P-01…P-17 y su paquete dueño: coinciden en 03, 05 y 06.
- **Código:** 106 pruebas verdes con PostgreSQL real (verificado hoy, 0 omitidas), build de documentación idempotente, 7 operaciones OpenAPI, migraciones V1/V2/V3/V14/V14_1, y los límites ya declarados en `AI_CONTEXT` §3 (stubs de crédito y reserva, `X-Test-Tenant`, sobre sin `correlationId`/`causationId`/`aggregateVersion`, integración de WF-30 pendiente) siguen siendo ciertos y no contradicen ningún documento.

## 6. Orden sugerido para corregir

1. **Decisiones (D-01, D-02, D-03, D-04):** resolverlas por escrito; D-01 puede requerir cambiar `OrderService` y su prueba o cambiar los consumidores de `OrderPlaced`.
2. **Erratas de contrato en `02` (D-05, D-06, D-07)** y en `06` (D-08): son ediciones de tablas; después `python scripts\build_docs.py`.
3. **Plan (D-09, D-10, D-11):** decidir seed mínimo y si E4 va antes de E2; asignar `ETag`/`If-Match`.
4. **Menores (m-01…m-15):** en la misma pasada de edición.
5. Cerrar con `mvn -o verify` contra PostgreSQL, build de docs y entrada en `AI_CONTEXT` §7.

Con correcciones 1–4 aplicadas (una sesión de trabajo de 2 h si las decisiones se toman en el momento), el diseño queda listo para empezar WF-30 (pruebas de integración) y después E2 sin ambigüedades de contrato.

## 7. Estado de corrección (25-dic-2026)

Los 12 hallazgos y los 15 menores quedaron aplicados en el fix pack del 25-dic (commit posterior a la línea base `d89ed04`). Cambios de código: `OrderService` emite `OrderDraftCreated` al crear el `DRAFT` y `OrderPlaced` al pasar a `PENDING_VALIDATION` dentro de `confirm`; `OrderController`, `OrderApiTest` y `OrderPostgresTest` alineados. Todo lo demás son ediciones de `docs/00`–`06` y regeneración de HTML/OpenAPI. Verificación: `mvn -B -o verify` contra PostgreSQL local → 106 pruebas, 0 fallos, 0 errores, 0 omitidas; `build_docs.py` sin avisos. Detalle en `AI_CONTEXT.md` §7.
