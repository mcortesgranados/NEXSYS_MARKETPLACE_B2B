# Módulo 4 — Diagramas UML del Marketplace B2B
## Vista estática y dinámica: 28 diagramas para explicar y defender el modelo

> **Alcance.** Este documento traduce `02_modelo_dominio_completo.md` y `03_analisis_y_arquitectura.md` a UML: casos de uso, paquetes, clases por *bounded context*, máquinas de estado y secuencias. No agrega reglas nuevas: cada clase, estado y mensaje viene de los documentos anteriores. Cuando algo no está modelado, se dice.

**Cómo se genera.** Los diagramas son SVG en línea, dibujados con un mini-kit propio (`scripts/uml_kit.py`) y definidos en `scripts/uml_diagrams.py`; `python scripts\build_docs.py` los inserta en este HTML. No hay Mermaid ni JavaScript de diagramación: el documento funciona sin internet, se imprime y respeta el tema oscuro.

> **Actualización 24-dic-2026.** Este documento incorpora los ajustes de `05_robustez.md`: `PROVISIONING_FAILED` y el evento `ProvisioningFailed` en `SM-03`; `inputsHash` en `PriceCalculation` (CD-04); `fxRate`, `fxRateDate`, `fxSource` y `roundingTotal` en `Invoice`, y `roundingAdjustment` en `InvoiceLine` (CD-09); `tenantId`, `eventVersion`, `nextAttemptAt`, `lastError` y `lockedUntil` en `OutboxEvent`, y el evento `ReconciliationMismatch` (CD-08, CD-12).

> **Revisión de coherencia 24-dic (segunda pasada).** `SM-06` (Shipment: `CREATED → PICKING → SHIPPED → IN_TRANSIT → DELIVERED`, alternos `FAILED`, `RETURNED`, `CANCELLED`) y los nombres `TrackingEvent`/`ProofOfDelivery` son la referencia para WF-38. La aprobación de descuento es `DiscountRequest` (CD-04); `QuoteApproval` (CD-06) queda como historial de decisiones. `draft_quote` (SD-06) devuelve un borrador sin persistir. `SD-01` usa el descuento del 12 % sobre umbral del 10 %.

> **Fix pack de coherencia 24-dic-2026 (cuarta pasada).** `OrderDraftCreated` al crear el `DRAFT` y `OrderPlaced` en `submit` (SD-02, CD-07); la transición de backorder la ejecuta Ordering (CD-05); `PriceList.partnerTier`/`isPublic` y `PriceRule.scope`/`scopeRef` (CD-04); `QuoteRejected` en SM-01 y `InvoiceOverdue`/`CreditNoteIssued` en SM-05; estado real del código en §8 (8 paquetes, `integration` con api/app/domain/infra, `SalesOrderLine` y `OrderFulfillment` implementados).

---

## 1. Mapa de los 28 diagramas

| # | Diagrama | Pregunta que responde | Fuente principal |
|---|---|---|---|
| 01 | UC-01 · Actores y casos de uso | ¿Quién usa el marketplace y para qué resultado de negocio? | doc 01 §3–4 · doc 03 §2 |
| 02 | PKG-01 · Estructura interna de un módulo | ¿Cómo se organiza cada contexto por dentro? | doc 03 §3.3 |
| 03 | PKG-02 · Dependencias entre módulos | ¿Qué paquete puede importar a qué? | doc 03 §3.3 y §4 |
| 04 | CD-01 · Red comercial y contratos | ¿Quién es el cliente, el sujeto de crédito y qué es un contrato? | doc 02 §4.2–4.3 |
| 05 | CD-02 · Fabricantes y proveedores | ¿Qué habilita una venta y de dónde sale el costo? | doc 02 §4.2 |
| 06 | CD-03 · Catálogo, productos y SKU | ¿Qué es un producto, un SKU y un bundle? | doc 02 §4.4 |
| 07 | CD-04 · Pricing y descuentos | ¿Cómo se forma un precio explicable y quién aprueba un descuento? | doc 02 §4.5 |
| 08 | CD-05 · Inventario y disponibilidad | ¿Qué es ATP, una reserva y una promesa de disponibilidad? | doc 02 §4.6 |
| 09 | CD-06 · Carrito y cotización | ¿Por qué una cotización tiene versiones inmutables? | doc 02 §4.7 |
| 10 | CD-07 · Orden, PO y fulfillment | ¿Qué guarda la orden y cómo se cumple? | doc 02 §4.8 |
| 11 | CD-08 · Suscripciones y renovaciones | ¿Cómo se modelan asientos, entitlement y renovación? | doc 02 §4.10 |
| 12 | CD-09 · Facturación | ¿Qué factura vive en el marketplace y cómo se corrige? | doc 02 §4.9 |
| 13 | CD-10 · Logística, seriales y RMA | ¿Cómo se traza un despacho y una devolución? | doc 02 §4.11 |
| 14 | CD-11 · Identidad, acceso y auditoría | ¿Cómo se aísla un tenant y cómo se prueba una acción sensible? | doc 02 §4.1 y §4.13 |
| 15 | CD-12 · Integración y confiabilidad | ¿Cómo se logra entrega al menos una vez sin duplicar efectos? | doc 02 §4.12 |
| 16 | SM-01 · QuoteVersion | ¿Qué transiciones de una versión de cotización son legales? | doc 02 §4.7 y §7 |
| 17 | SM-02 · SalesOrder | ¿Cuándo se confirma, se cumple y se cierra una orden? | doc 02 §4.8 y §7 |
| 18 | SM-03 · Subscription | ¿Cuándo una suscripción está activa, suspendida o cancelada? | doc 02 §4.10 y §7 |
| 19 | SM-04 · Renewal | ¿Cuándo una renovación se completa o fracasa? | doc 02 §4.10 y §7 |
| 20 | SM-05 · Invoice | ¿Qué le puede pasar a una factura ya emitida? | doc 02 §4.9 y §7 |
| 21 | SM-06 · Shipment | ¿Qué le puede pasar a un envío? | doc 02 §4.11 y §7 |
| 22 | SM-07 · StockReservation | ¿Qué le puede pasar a una reserva de stock? | doc 02 §4.6 y §7 |
| 23 | SD-01 · Cotizar 50 portátiles | ¿Cómo se calcula, versiona y aprueba una cotización? | doc 01 §10 · doc 03 §5.1 |
| 24 | SD-02 · Convertir cotización en orden | ¿Cómo se garantiza idempotencia, reserva y evento? | doc 03 §5.1 y §5.4 |
| 25 | SD-03 · Aprovisionar 100 asientos cloud | ¿Cuándo una suscripción pasa a ACTIVE? | doc 01 §10 · doc 03 §5.2 |
| 26 | SD-04 · Cambio de asiento con prorrateo | ¿Cómo se cobra un alta o baja de asientos? | doc 01 §2 · doc 02 §4.10 |
| 27 | SD-05 · Renovación de suscripción | ¿Cómo se renueva sin duplicar ni cobrar de más? | doc 03 §5.2 |
| 28 | SD-06 · Copiloto con tool calling | ¿Cómo usa la IA datos del dominio sin inventarlos ni escribirlos? | doc 03 §7 |

---

## 2. Notación y convenciones

| Símbolo | Significado en este documento |
|---|---|
| Caja con banda azul y «agregado raíz» | Raíz de agregado: única puerta de entrada para modificar el estado de sus hijos |
| «entidad» | Objeto con identidad propia; se modifica a través de su raíz |
| «objeto de valor» con borde punteado | Value object inmutable (caso visible: `Money`) |
| Rombo relleno ◆ | Composición: el hijo no existe sin la raíz y vive en el mismo agregado |
| Flecha discontinua abierta | Dependencia: usa, conoce o referencia por ID o versión; no posee |
| `1`, `0..*`, `1..*`, `0..1` | Multiplicidades en los extremos de la relación |
| Rectángulo redondeado | Estado de un agregado |
| Círculo relleno / círculo doble | Estado inicial / estado final |
| Flecha sólida | Transición o llamada síncrona |
| Flecha discontinua en secuencia | Retorno de la llamada |

Tres decisiones de estilo que conviene poder defender:

1. **No hay herencia en el modelo de dominio.** Los agregados se componen y los valores se modelan como objetos de valor; por eso no hay triángulos de generalización. Si un día un `PriceRule` necesitara jerarquía, se evaluaría antes si no es mejor una composición de condiciones.
2. **Los diagramas de clases muestran atributos, no getters ni setters.** El comportamiento que importa está en las máquinas de estado (`QuoteVersion.approve()`, `SalesOrder.confirm()`, `Subscription.activate()`) y en las invariantes descritas en `02_modelo_dominio_completo.md` §4.
3. **Entre contextos no hay claves foráneas cruzadas.** Cuando un diagrama necesita una clase de otro contexto (por ejemplo `Sku` desde pricing) aparece como referencia textual (`skuId`) y no como caja: el acceso es por ID o por interfaz publicada.

---

## 3. Casos de uso

### 3.1 UC-01 · Actores y casos de uso

@@UML(uc-01)@@

Cuatro roles, cuatro responsabilidades distintas:

- **Reseller (comprador autorizado):** cotiza, ordena, aprovisiona suscripciones y consulta al copiloto. Todo ocurre dentro de su tenant, su contrato y las autorizaciones de fabricante vigentes.
- **Ejecutivo comercial de Nexsys:** aprueba descuentos fuera de política y gobierna catálogo, precios y contratos. No puede aprobar su propia excepción (segregación de funciones, doc 02 §4.13).
- **Finanzas y crédito:** responde por el cupo y por la facturación. El marketplace no reemplaza al ERP como libro mayor.
- **Operaciones y fabricante:** responden por stock, despacho, entitlement y RMA.

El **cliente final no es actor** del marketplace: es contexto de licenciamiento y pertenece al reseller. El **fabricante** tampoco entra como usuario al portal: se integra por API (`POST /entitlements`, reportes de consumo).

Lo que el diagrama deliberadamente **no** tiene: relaciones «include»/«extend» ni casos de uso de CRUD («crear producto», «editar partner»). Un caso de uso describe un resultado de negocio, no una pantalla.

---

## 4. Paquetes: cómo se ordena el monolito modular

### 4.1 PKG-01 · Estructura interna de un módulo

@@UML(pkg-01)@@

Cada contexto se corta en las mismas cuatro capas: `api` (controladores y DTOs), `app` (servicio de aplicación con la transacción), `domain` (agregados, objetos de valor, reglas, eventos y puertos de repositorio) e `infra` (JPA, outbox, adaptadores). La dependencia siempre apunta hacia el dominio.

> **Decisión revisada el 24-dic (coherencia con el código existente).** El agregado puede llevar anotaciones JPA (`@Entity`, `@Column`, `@Version`); lo que `domain` no puede importar es Spring MVC, Jackson, servicios de aplicación ni otros contextos. Así lo hace el código actual (`Product`, `Sku`, `Tenant`, `Partner`, `PriceList`, `PriceListItem`) y así lo hace cumplir `DomainPurityTest` de WF-01. La variante «dominio en Java puro + `JpaEntity` y `Mapper` en `infra» queda como refactor opcional, no como regla bloqueante.

En el código actual, `tenancy` ya tiene esa forma (`api`, `app`, `domain`, `infra`); `catalog`, `network` y `pricing` tienen `domain` e `infra` y aún les faltan `app` y `api`. El ejemplo `pricing` es el más exigente: el precio es una decisión de dominio y debe poder probarse con JUnit sin Spring.

### 4.2 PKG-02 · Dependencias permitidas entre módulos

@@UML(pkg-02)@@

Las reglas que el diagrama hace visibles:

- `api` es delgada: autoriza, valida y delega en un servicio de aplicación; no contiene reglas.
- Los contextos de orquestación (`sales`, `ordering`, `billing`, `subscriptions`, `logistics`) coordinan el caso de uso y consultan a los de soporte (`network`, `catalog`, `pricing`, `inventory`).
- Los contextos de soporte **no conocen** a los de orquestación: si necesitan reaccionar (por ejemplo, liberar una reserva al cancelarse una orden), consumen eventos, no llaman hacia arriba.
- `integration` es el único lugar con clientes HTTP externos y productores Kafka; `api` nunca llama a un ERP.
- `shared` es un kernel deliberadamente pequeño (`Money`, IDs, `DomainException`, eventos). Si empieza a acumular reglas de negocio, se rechaza en revisión de código. La base de tenant, identidad, acceso y auditoría son los contextos `tenancy`, `identity` y `audit` (en el código actual solo existe `tenancy`); la lista canónica está en `06` §3.6.
- La regla se hace cumplir con pruebas de arquitectura (ArchUnit), todavía pendientes de agregar al proyecto.

---

## 5. Diagramas de clases por *bounded context*

Doce contextos, un diagrama por contexto. Las cajas con «agregado raíz» son las únicas que se cargan y guardan completas; las «entidad» solo cambian a través de su raíz.

### 5.1 CD-01 · Red comercial y contratos

@@UML(cd-01)@@

- `Partner` es el comprador y el sujeto de crédito. `PartnerContact`, `PartnerAddress` y `EndCustomer` se componen con él (rombo relleno).
- `Contract` cuelga del partner y del fabricante; `ContractRule` (prioridad, `stackable`, `valueJson`) y `ContractCommitment` (mínimos por periodo, consumo acumulado) son parte del agregado.
- Cardinalidades: Tenant 1─* Partner (`tenantId` en toda tabla comercial); Partner 1─* {Contact, Address, EndCustomer, Contract}; Contract 1─* {Rule, Commitment}.
- Invariantes visibles: un contrato vencido no aplica reglas; un partner bloqueado por riesgo no confirma órdenes; la dirección fiscal no cambia retroactivamente en una orden emitida.

### 5.2 CD-02 · Fabricantes y proveedores

@@UML(cd-02)@@

- `Manufacturer` 1─* `ManufacturerProgram` y 1─* `ManufacturerAuthorization` (partner, tipo, territorio, segmento, vigencia); `Certification` relaciona partner y fabricante con su vigencia.
- `Supplier` 1─* `SupplierProduct` (costo, lead time, mínimo) y 1─* `SupplierPurchaseOrder` (la PO que Nexsys envía al proveedor).
- Invariantes: sin autorización vigente no se compra al fabricante; una certificación vencida no habilita la venta; el costo del proveedor nunca se expone al reseller.

### 5.3 CD-03 · Catálogo, productos y SKU

@@UML(cd-03)@@

- `Catalog` 1─* `Category` (jerárquica por `parentId`) 1─* `Product` 1─* `Sku`.
- `Product` 1─* `ProductAttribute`; `Sku` 1─* `SkuAttributeValue`, que referencia a `ProductAttribute` por `attributeId` (dependencia punteada).
- `Bundle` 1─* `BundleItem`; cada ítem apunta a un `Sku` (0..* a 1). El agregado impide que un bundle se contenga a sí mismo, directa o indirectamente.
- El precio **no** aparece en este contexto. `ProductDocument` y `ProductEquivalence` existen en doc 02 §4.4 y se omitieron del dibujo para no llenarlo de catálogo de referencia.

### 5.4 CD-04 · Pricing y descuentos

@@UML(cd-04)@@

- `PriceList` 1─* `PriceListItem` (SKU, precio, cantidad mínima, término, base de precio) y 1─* `PriceRule` (tipo, condiciones, ajuste, prioridad, `stackable`, vigencia).
- `PriceCalculation` es un registro inmutable: guarda `priceListVersion`, `breakdownJson`, `validUntil` e `inputsHash`, el hash de sus entradas que permite reproducir el cálculo y probar que no cambió (P-06). Sus flechas discontinuas son dependencias «usa» hacia la lista y hacia `Money`.
- `DiscountRequest` depende de `DiscountPolicy`: si el porcentaje pedido supera `requiresApprovalAbove`, exige aprobación; `maxPercent` es el tope duro.
- `Promotion` (programas del fabricante) se omitió del dibujo; vive en el mismo contexto y se documenta en doc 02 §4.5.
- Regla de oro visible en la nota: la IA no calcula precios, solo consulta y explica un `PriceCalculation`.
- `PriceList` distingue `partnerTier` e `isPublic` (precedencia contrato → tier → pública) y `PriceRule` lleva `scope`/`scopeRef` para desempatar por especificidad SKU > PRODUCT > CATEGORY > MANUFACTURER (`05` §4.2, WF-16).

### 5.5 CD-05 · Inventario y disponibilidad

@@UML(cd-05)@@

- `InventoryNode` 1─* `StockItem` (un SKU por nodo); `StockItem` 1─* `StockReservation` y 1─* `StockMovement`.
- `StockItem` 1─* `AvailabilityPromise`: cada promesa es una foto con `source` y `observedAt`, no un número «en tiempo real» sin evidencia.
- Invariantes: `onHand ≥ reserved + allocated + safetyStock` o backorder explícito; una reserva no supera el ATP; la reserva expirada se libera con evento; `version` habilita bloqueo optimista.
- En cloud, la «disponibilidad» es capacidad y entitlement, no stock físico (ver CD-08).
- La transición `BACKORDER → ALLOCATED` la ejecuta Ordering al consumir `InventoryReserved`; Inventory no escribe `SalesOrder` (regla de propiedad de `05` §2.1).

### 5.6 CD-06 · Carrito y cotización versionada

@@UML(cd-06)@@

- `Cart` 1─* `CartLine` es un agregado independiente: la cotización nace del carrito, pero no lo referencia estructuralmente.
- `Quote` 1─* `QuoteVersion` 1─* `QuoteLine`; `Quote` 1─* `QuoteApproval`.
- Inmutabilidad: cada `QuoteLine` congela `priceCalculationId` y `availabilitySnapshotId`. Si cambia precio, cantidad, término o condición se crea otra versión; `QuoteVersion` tiene `snapshotHash` para probar qué se cotizó.
- Una versión `SENT` no se edita; `CONVERTED` ocurre una sola vez por versión (idempotencia).

### 5.7 CD-07 · Orden, PO y fulfillment

@@UML(cd-07)@@

- `SalesOrder` 1─* `SalesOrderLine` (con `reservationId`), 1─* `OrderFulfillment` (STOCK, DROP_SHIP, PROVISIONING) y 1─* `OrderStatusHistory` (append-only: de dónde a dónde, quién, cuándo).
- `SalesOrder` → `PurchaseOrder` (0..1): es la PO del cliente como documento de referencia (`customerPoId`). La PO a proveedor es tipo `SUPPLIER` y se detalla en CD-02.
- `idempotencyKey` es única por tenant; `creditStatus` y `total` quedan congelados al confirmar.

### 5.8 CD-08 · Suscripciones y renovaciones

@@UML(cd-08)@@

- `Subscription` 1─* `SeatChange` (fecha efectiva, delta, `quantityAfter`, prorrateo), 1─* `Entitlement` (id del fabricante, asientos, vigencia) y 1─* `Renewal`.
- El compromiso trienal vive en `Contract` (CD-01): `ContractCommitment` y su consumo por periodo se monitorean aunque la facturación sea mensual.
- Invariantes: la cantidad de asientos nunca es negativa; no se activa sin entitlement; la cancelación solo es válida en la ventana del fabricante; el entitlement se reconcilia contra el fabricante y la diferencia emite `ReconciliationMismatch` con evidencia y abre un caso.
- Fallo permanente: tras agotar los reintentos de aprovisionamiento (5 por defecto) la `Subscription` queda en `PROVISIONING_FAILED` y no se factura; el evento `ProvisioningFailed` avisa a Billing, Operations, CRM y Auditoría.

### 5.9 CD-09 · Facturación

@@UML(cd-09)@@

- `Invoice` 1─* `InvoiceLine`, 1─* `CreditNote`, 1─* `PaymentAllocation`.
- La suma de líneas debe cuadrar con subtotal, impuestos y total. Una factura emitida no se modifica: se corrige con nota crédito.
- Dinero exacto: `Invoice` congela `fxRate`, `fxRateDate` y `fxSource` cuando la moneda no es la de la lista, y expone `roundingTotal`; el residuo de redondeo de cada línea queda en `InvoiceLine.roundingAdjustment`, de modo que `sum(line.total) = invoice.total` al centavo (P-05).
- El marketplace guarda el documento comercial y su conciliación; la factura fiscal se emite en el ERP (`externalRef`). No se factura una orden no confirmada.

### 5.10 CD-10 · Logística, seriales y RMA

@@UML(cd-10)@@

- `Shipment` 1─* `ShipmentLine`, 1─* `TrackingEvent` y 1─0..1 `ProofOfDelivery`.
- `ShipmentLine` 0..1─1 `Serial`: el serial es la unidad trazable; `Serial` 1─* `Rma`.
- Invariantes: un serial no puede estar en dos envíos activos; no se entrega más de lo despachado; un RMA exige orden, serial y evidencia; la entrega parcial actualiza la orden, no la cierra.

### 5.11 CD-11 · Identidad, acceso y auditoría

@@UML(cd-11)@@

- `Tenant` 1─* `UserAccount` y 1─* `ApiCredential`. `UserAccount` *─* `Role` y `Role` *─* `Permission` (tablas de enlace `user_role` y `role_permission` en doc 02 §6).
- `AccessPolicy` evalúa rol, recurso, acción y condición (`conditionJson`, `effect`); ninguna regla basta con un `WHERE tenant_id = ?`.
- `AuditEvent` es append-only y registra actor, recurso, antes/después y `correlationId`. Un secreto se guarda como hash y nunca se devuelve por API.

### 5.12 CD-12 · Integración y confiabilidad

@@UML(cd-12)@@

- `IntegrationEndpoint` 1─* `MappingRule` versionada; el outbox publica y el consumidor registra `InboxMessage`.
- `OutboxEvent` se escribe en el mismo commit que el cambio de negocio; la flecha «se publica al menos una vez» es el contrato con el consumidor. Lleva `tenantId` y `eventVersion` para enrutar y versionar el mensaje, y `nextAttemptAt`, `lastError` y `lockedUntil` para que el relay reclame pendientes con `SKIP LOCKED`, reintente con backoff observable y no los tome dos veces.
- Una discrepancia de reconciliación entre sistemas se publica como `ReconciliationMismatch` (Integration → Operations, Audit).
- `IdempotencyRecord` tiene clave única por tenant y operación; `InboxMessage` deduplica por `(consumer, messageId)`.
- Un mapping nuevo no rompe eventos históricos porque cada `InboxMessage` conserva el mensaje original.

---

## 6. Máquinas de estado

Una tabla de estados no impide un estado inválido; una máquina de estados sí. Cada agregado con ciclo de vida expone métodos que validan la transición y rechazan el resto con `DomainException` (traducida a un 409 por `ApiExceptionHandler`). Las flechas discontinuas representan reintentos o correcciones que abren una nueva versión.

### 6.1 SM-01 · QuoteVersion

@@UML(sm-01)@@

- **Camino principal:** DRAFT → PENDING_APPROVAL → APPROVED → SENT → ACCEPTED → CONVERTED.
- **Alternos:** REJECTED (vuelve a DRAFT como versión corregida), CANCELLED, EXPIRED (vence `validUntil`) y SUPERSEDED (se creó una versión nueva).
- **Transiciones prohibidas:** editar una versión `SENT`; convertir una `EXPIRED`; convertir dos veces.
- **Aprobación de descuento:** aprobar crea una versión nueva N+1 recalculada en `APPROVED` y marca N como `SUPERSEDED`; rechazar deja N en `REJECTED`. `quote_approval` es historial de Sales y lo escribe `QuoteApprovalPort`.
- **Eventos:** `QuoteVersioned`, `QuoteApproved`, `QuoteSent`, `QuoteAccepted`, `QuoteConverted`, `QuoteExpired`, `QuoteRejected`.

### 6.2 SM-02 · SalesOrder

@@UML(sm-02)@@

- **Camino principal:** DRAFT → PENDING_VALIDATION → CONFIRMED → ALLOCATED → PARTIALLY_FULFILLED → FULFILLED → INVOICED → CLOSED.
- **Alternos:** ON_HOLD (crédito), BACKORDER (sin ATP), CANCELLED y RETURNED (RMA con nota crédito).
- **Transiciones prohibidas:** confirmar sin crédito o sin ATP reservado; cancelar una orden facturada sin nota crédito.
- **Eventos:** `OrderDraftCreated` (en `DRAFT`), `OrderPlaced` (en `submit`, `PENDING_VALIDATION`), `OrderConfirmed`, `OrderAllocated`, `OrderPartiallyFulfilled`, `OrderFulfilled`, `OrderCancelled`.

### 6.3 SM-03 · Subscription

@@UML(sm-03)@@

- **Camino principal:** DRAFT → PROVISIONING → ACTIVE → PAST_DUE → SUSPENDED → CANCELLED, con salida a EXPIRED al terminar el término.
- **Retorno:** la suspensión se levanta al regularizar el pago (SUSPENDED → ACTIVE).
- **Fallo de aprovisionamiento:** tras agotar los reintentos (5 por defecto) la suscripción pasa a PROVISIONING_FAILED; desde ahí solo se reintenta o se cancela con reverso, y no se factura.
- **Transiciones prohibidas:** activar sin entitlement o con asientos distintos; cancelar fuera de la ventana permitida por fabricante o contrato.
- **Eventos:** `SubscriptionActivated`, `SeatChanged`, `RenewalDue`, `SubscriptionCancelled`, `ProvisioningFailed`.

### 6.4 SM-04 · Renewal

@@UML(sm-04)@@

- **Camino principal:** SCHEDULED → QUOTED → PENDING_PAYMENT → RENEWED.
- **Alternos:** FAILED (rechazo de pago o crédito, con reintento) y LAPSED (vence el plazo sin renovar).
- **Transiciones prohibidas:** renovar sin pago o crédito aprobado; renovar dos veces el mismo periodo.
- **Eventos:** `RenewalDue`, `RenewalQuoted`, `RenewalCompleted`, `RenewalLapsed`.

### 6.5 SM-05 · Invoice

@@UML(sm-05)@@

- **Camino principal:** DRAFT → ISSUED → PARTIALLY_PAID → PAID, con OVERDUE al vencer el plazo.
- **Alternos:** VOID (antes de emitir) y CREDITED (nota crédito total o parcial).
- **Transiciones prohibidas:** modificar una factura emitida; emitir sin líneas.
- **Eventos:** `InvoiceIssued`, `InvoiceOverdue`, `CreditNoteIssued` (`PaymentReceived` lo produce Integration (ERP) y Billing lo consume para aplicar `PaymentAllocation`).

### 6.6 SM-06 · Shipment

@@UML(sm-06)@@

- **Camino principal:** CREATED → PICKING → SHIPPED → IN_TRANSIT → DELIVERED.
- **Alternos:** CANCELLED (antes de despachar), FAILED (novedad en tránsito, con reintento) y RETURNED (RMA).
- **Transiciones prohibidas:** entregar más de lo despachado; reenviar un serial ya activo.
- **Eventos:** `ShipmentDispatched`, `ShipmentDelivered`, `RmaRequested`, `RmaCompleted`.

### 6.7 SM-07 · StockReservation

@@UML(sm-07)@@

- **Camino principal:** HELD → CONFIRMED; alternos RELEASED (la orden se cancela) y EXPIRED (vence `expiresAt`).
- **Transiciones prohibidas:** confirmar una reserva expirada; reservar más que el ATP.
- **Eventos:** `InventoryReserved`, `InventoryReleased`, `BackorderCreated`.

---

## 7. Diagramas de secuencia

Cada secuencia muestra una sola cosa que el sistema debe garantizar. Las llamadas entre módulos son en proceso (monolito modular); lo único que sale del proceso es la publicación por outbox.

### 7.1 SD-01 · Cotizar 50 portátiles

@@UML(sd-01)@@

- El precio se calcula **una vez** en Pricing y se devuelve con su desglose y su vigencia; Sales no lo recalcula.
- La versión v1 congela `priceCalculationId` y `availabilitySnapshotId`. **La cotización no reserva stock ni cupo de crédito.**
- El descuento del 12 % supera el umbral del 10 % (`requiresApprovalAbove`, WF-17) y pasa por Aprobaciones: se aplica el 10 % automático y el 2 % restante queda en un `DiscountRequest` `PENDING_APPROVAL` sin aplicar; el aprobador es un gerente comercial, no el solicitante.

### 7.2 SD-02 · Convertir cotización en orden

@@UML(sd-02)@@

- La orden, la reserva y el `OutboxEvent` se escriben en **una sola transacción**: o pasa todo o no pasa nada.
- `Idempotency-Key` evita órdenes duplicadas: un reintento del reseller devuelve la misma orden, no una nueva.
- El relay publica al menos una vez y marca `publishedAt`; el consumidor ERP deduplica por `messageId` y reintenta con DLQ.

### 7.3 SD-03 · Aprovisionar 100 asientos cloud

@@UML(sd-03)@@

- La suscripción pasa a ACTIVE solo cuando Integration devuelve un entitlement emitido por el fabricante; el `POST /entitlements` es idempotente.
- Billing emite el cargo del término después de la activación.
- Si el fabricante falla, Integration reintenta con backoff hasta 5 veces; al agotarlos la suscripción pasa a PROVISIONING_FAILED, se emite `ProvisioningFailed` con alerta a Operations y **no se factura**. Desde ahí solo se reintenta (vuelve a PROVISIONING) o se cancela con reverso. Nunca se activa con un entitlement inventado.

### 7.4 SD-04 · Cambio de asiento con prorrateo

@@UML(sd-04)@@

- `SeatChange` guarda delta, `quantityAfter` y fecha efectiva; Billing calcula el monto proporcional con el período restante.
- El entitlement del fabricante se actualiza y se reconcilia; la diferencia abre un caso.
- La cantidad de asientos no puede quedar negativa.

### 7.5 SD-05 · Renovación de suscripción

@@UML(sd-05)@@

- El scheduler dispara `RenewalDue` a T-60 días y crea un `Renewal` en SCHEDULED.
- La renovación es idempotente por `dueDate`: no se completa sin cupo o pago aprobado y no puede ejecutarse dos veces para el mismo periodo.
- Al completarse se extiende el entitlement en el fabricante y se factura el nuevo término.

### 7.6 SD-06 · Copiloto con tool calling

@@UML(sd-06)@@

- El LLM **propone** la llamada; el copiloto la ejecuta con el token del usuario y contra el dominio. La identidad del LLM no reemplaza la del usuario.
- Todas las tools son de lectura salvo `draft_quote`, que devuelve un borrador: la escritura requiere confirmación humana (HITL).
- Cada tool deja traza para auditoría y para el set de evaluación; el precio y el stock citados salen de `PriceCalculation` y de `AvailabilityPromise`, no del modelo.

---

## 8. Correspondencia con el código y la arquitectura

| Elemento del UML | Dónde vive en el diseño | Estado al 24-dic-2026 |
|---|---|---|
| PKG-01 (capas del módulo) | doc 03 §3.3 | `tenancy`, `ordering`, `integration` y `shared` con api/app/domain/infra; `catalog`, `network`, `pricing` y `audit` con domain/infra |
| PKG-02 (módulos) | doc 03 §3.3 | 13 contextos + `shared` diseñados; 8 paquetes existen como código (`tenancy`, `ordering`, `catalog`, `network`, `pricing`, `audit`, `integration`, `shared`); ArchUnit en verde |
| CD-11 · `Tenant` | `tenancy/domain` | Implementado; `UserAccount`, `Role`, `AccessPolicy`, `AuditEvent` diseñados (`AuditEvent` con entidad) |
| CD-03 · `Product`, `Sku` | `catalog/domain` | `Product` y `Sku` con estados; `Category`, `Attribute`, `Bundle` diseñados |
| CD-01 · `Partner` | `network/domain` | `Partner` implementado; `Contract`, `Manufacturer`, `Supplier` diseñados |
| CD-04 · `PriceList`, `PriceListItem` | `pricing/domain` | Implementados; `PriceRule` y `PriceCalculation` diseñados |
| CD-04 · `Money` | `shared/domain/Money` | Implementado como objeto de valor |
| CD-07 · `SalesOrder` | `ordering/domain` | Implementado (máquina de estados, historial, bloqueo optimista, `SalesOrderLine`, `OrderStatusHistory`, `OrderFulfillment`); `PurchaseOrder` diseñado |
| CD-02, CD-05, CD-06, CD-08 a CD-10 | paquetes por construir | Diseñados en doc 02 §4 y en este documento; sin código todavía |
| SM-01 a SM-07 | métodos de los agregados | `SM-02` implementada en `SalesOrder`; el resto definido aquí y en doc 02 §7 |
| SD-02 · outbox + relay + inbox | `shared` + `integration` | `OutboxEvent`, `InboxMessage` e `IdempotencyRecord` implementados; relay, sweeper, replay e inbox en código (WF-30); prueba de integración PostgreSQL pendiente |
| SD-06 · tools del copiloto | `ai-copilot/` (FastAPI) | Diseñado en doc 03 §7; repositorio aún sin crear |

**Pruebas actuales:** 106 en verde, 0 fallos, 0 omitidas (incluye PostgreSQL real; `mvn verify` con `NEXSYS_TEST_DB_URL`).

### 8.1 Qué diagrama mostrar según la pregunta

| Si preguntan... | Mostrar | Y decir |
|---|---|---|
| ¿Cómo modelaste el dominio? | CD-04, CD-06, CD-07 | «El precio no es un atributo del producto: es un cálculo inmutable que se congela en una versión de cotización» |
| ¿Cómo evitás órdenes duplicadas? | SD-02 y CD-12 | «Idempotencia en el borde, una transacción local, outbox y deduplicación en el consumidor» |
| ¿Cómo se integra con ERP y fabricantes? | SD-03, SD-05 y CD-02 | «El ERP es sistema de registro de factura y cartera; el fabricante, de entitlement; el marketplace publica hechos» |
| ¿Qué hace la IA exactamente? | SD-06 y PKG-01 | «Propone tool calls, las ejecuta el copiloto contra el dominio y nada se escribe sin confirmación humana» |
| ¿Por qué monolito modular y no microservicios? | PKG-01 y PKG-02 | «El precio, la reserva y la orden comparten transacción; las fronteras se defienden con paquetes y pruebas, y se extraen cuando hay una razón medida» |
| ¿Cómo se cobra un cambio de asientos? | SD-04 y SM-03 | «Con fecha efectiva, prorrateo calculado por Billing y reconciliación del entitlement» |

### 8.2 Límites de estos diagramas

- No se dibujaron los módulos de comisiones, rebates, deal registration ni multi-país/multi-moneda: están en la evolución de doc 01 §10 y no tienen modelo detallado todavía.
- No hay diagrama de clases del copiloto: su diseño (tools, RAG, evals, HITL) está en doc 03 §7 y se expresaría como componentes, no como agregados de dominio.
- El modelo de lectura (búsqueda, reportes) no se dibuja: comparte tablas con los agregados y se documenta en doc 02 §9.
- Las secuencias muestran el camino feliz con sus puntos de retorno; los fallos se explican en doc 03 §5.1–5.4 y en doc 05 (reintentos, DLQ, reconciliación). El desenlace `PROVISIONING_FAILED` de SD-03 está en §7.3 y en `SM-03`, no como una segunda rama dibujada.

---

## 9. Mantenimiento de este documento

1. El texto vive en `docs/04_diagramas_uml.md`; cada figura es un marcador `@@UML(clave)@@`.
2. La geometría de cada diagrama vive en `scripts/uml_diagrams.py` (un `@builder` por clave) y el motor en `scripts/uml_kit.py`.
3. `python scripts\build_docs.py` regenera `docs/index.html`, `docs/03_analisis_y_arquitectura.html` y este `docs/04_diagramas_uml.html`. Si queda un marcador sin resolver, el build falla en lugar de publicar una página incompleta.

Claves disponibles: `uc-01`, `pkg-01`, `pkg-02`, `cd-01` a `cd-12`, `sm-01` a `sm-07` y `sd-01` a `sd-06`.
