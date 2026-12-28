# Módulo 2 — Modelo de dominio completo del Marketplace B2B
## Agregados, datos, APIs y fases para cubrir los 24 módulos

> **Alcance:** este documento es el mapa maestro del marketplace completo. Cada uno de los 24 módulos tiene un bounded context, un agregado responsable, tablas, reglas, eventos y una superficie de API. La implementación se hace por fases, pero ningún módulo queda fuera del diseño.

> **Fix pack de coherencia 24-dic-2026 (cuarta pasada, cierre de la auditoría de diseño).** Se incorporaron al modelo: `reservedAmount` y la vista `credit_account`/`credit_exposure` (libro de cupo, P-17); `stock_reservation.order_line_id` con su único parcial, `serial.active_shipment_id`, `payment_allocation`, `quote_transition`, `renewal UNIQUE (subscription_id, due_date)` y la cadena de auditoría (`sequence`, `hash`, `previous_hash`, `before_hash`, `after_hash`, `audit_chain_head`); `PriceList.partnerTier`/`isPublic` y `PriceRule.scope`/`scopeRef`; `SalesOrder.quoteVersionId`; eventos `OrderDraftCreated` (al crear el `DRAFT`) y `OrderPlaced` (en `submit`); `PaymentReceived` con productor único `Integration (ERP)`; la transición de backorder la ejecuta Ordering. Detalle en `outputs/auditoria_diseno_2026-12-24.md`.

---

## 1. Decisión de alcance

El marketplace se construye completo, no como un demo. La diferencia entre un prototipo y un producto empresarial está en cuatro cosas:

1. **Fronteras explícitas:** cada módulo tiene un dueño de datos y no se convierte en un CRUD gigante.
2. **Invariantes:** el sistema impide estados inválidos, no solo los muestra.
3. **Trazabilidad:** toda decisión comercial deja evidencia: quién, cuándo, con qué regla, con qué versión.
4. **Operación:** el sistema se recupera de fallos parciales, reintenta, deduplica y reconcilia.

La arquitectura inicial sigue siendo **monolito modular** con módulos internos claros. El objetivo es tener el alcance completo sin pagar el costo de microservicios antes de que las fronteras estén estables.

---

## 2. Principios de modelado

| Principio | Decisión | Consecuencia |
|---|---|---|
| Bounded context | Cada contexto tiene su modelo y su lenguaje | No se comparte un `Product` genérico entre catálogo, pricing, inventario y facturación |
| Agregado | Las invariantes se protegen dentro de un agregado | Los servicios de aplicación orquestan; las entidades deciden |
| Referencias | Entre contextos se referencia por ID | No hay FK cruzadas fuera del contexto; se usan proyecciones/consultas |
| Multi-tenancy | `tenant_id` en toda tabla comercial + autorización por recurso | No basta un `WHERE tenant_id = ?`; se necesita política y pruebas de aislamiento |
| Dinero | Value object `Money(amount, currency)` con `BigDecimal` | Nunca `double`; reglas de redondeo explícitas |
| Tiempo | Fechas efectivas, zona horaria y versión | Los cálculos de prorrateo y renovación no dependen del reloj del servidor |
| Concurrencia | Optimistic locking con `version` | Reservas, cupo y stock no se sobreasignan |
| Auditoría | Campos de auditoría + `audit_event` | Toda operación sensible es reconstruible |
| Eventos | Outbox transaccional + eventos versionados | Los consumidores pueden reintentar sin duplicar efectos |
| Idempotencia | `Idempotency-Key` en comandos críticos | Un reintento de orden, pago o webhook no duplica el efecto |
| Estado | Máquinas de estado explícitas | No se actualiza un `status` sin validar transición |

---

## 3. Mapa de contextos y módulos

| # | Módulo | Bounded context | Fase | Agregado raíz | Responsabilidad |
|---|---|---|---|---|---|
| 1 | Multi-tenancy | Platform / Identity | 1 | `Tenant` | Aislar datos, roles, configuración y ciclo de vida del partner |
| 2 | Gestión de fabricantes | Network | 1 | `Manufacturer` | Portafolio, programas, certificaciones, territorios y condiciones |
| 3 | Gestión de proveedores | Network | 1 | `Supplier` | Proveedores de producto/servicio, costos, lead time y compras |
| 4 | Catálogo centralizado | Catalog | 1 | `Catalog` | Organización, atributos, categorías, documentos y publicación |
| 5 | Productos y SKU | Catalog | 1 | `Product` | Producto comercial, SKU, atributos, bundles y equivalencias |
| 6 | Pricing Engine | Pricing | 2 | `PriceList` | Precio contextual, explicable, versionado y con vigencia |
| 7 | Descuentos comerciales | Pricing | 2 | `DiscountPolicy` | Reglas, promociones, aprobaciones y topes de descuento |
| 8 | Contratos | Network | 1 | `Contract` | Condiciones, términos, compromisos, moneda y vigencia |
| 9 | Inventarios | Inventory | 2 | `InventoryNode` | Stock por nodo, movimientos, reservas y costos |
| 10 | Disponibilidad | Inventory | 2 | `AvailabilityPromise` | ATP, lead time, backorder y fuente con timestamp |
| 11 | Carrito | Sales | 2 | `Cart` | Intención de compra, expiración y recálculo |
| 12 | Cotizaciones | Sales | 2 | `Quote` | Versiones inmutables, aprobaciones, vigencia y conversión |
| 13 | Órdenes de compra | Ordering | 2 | `PurchaseOrder` | PO del cliente y PO a proveedor, con trazabilidad |
| 14 | Order Management | Ordering | 2 | `SalesOrder` | Estado, líneas, fulfillment, crédito y cancelaciones |
| 15 | Facturación | Billing | 3 | `Invoice` | Factura, notas crédito, impuestos, moneda y conciliación |
| 16 | Suscripciones | Subscriptions | 3 | `Subscription` | Término, asientos, entitlement y aprovisionamiento |
| 17 | Renovaciones | Subscriptions | 3 | `Renewal` | Vencimientos, prorrateo, auto-renovación y compromisos |
| 18 | Logística | Logistics | 3 | `Shipment` | Despacho, tracking, seriales, POD y RMA |
| 19 | Gestión de clientes | Network | 1 | `Partner` | Resellers, VARs, ISVs, integradores y end users |
| 20 | Integración ERP | Integration | 3 | `IntegrationEndpoint` | Órdenes, facturas, cartera, inventario y conciliación |
| 21 | Integración CRM | Integration | 3 | `IntegrationEndpoint` | Cuentas, oportunidades, actividades y renovaciones |
| 22 | Integración con fabricantes | Integration | 3 | `IntegrationEndpoint` | Catálogo, precios, stock, aprovisionamiento y entitlements |
| 23 | Seguridad | Platform / Identity | 1 | `AccessPolicy` | Autenticación, autorización, secretos, tenant y auditoría |
| 24 | Auditoría | Platform / Audit | 1 | `AuditEvent` | Evidencia inmutable de acciones y cambios |

> **Nota:** "Órdenes de compra" cubre dos documentos distintos: la PO que envía el reseller (`CustomerPurchaseOrder`) y la PO que Nexsys envía al fabricante/proveedor (`SupplierPurchaseOrder`). No se deben confundir.

---

## 4. Agregados, entidades e invariantes

### 4.1 Tenant y acceso

**Agregado:** `Tenant`

- `Tenant`: `id`, `code`, `name`, `type` (NEXSYS, RESELLER, MANUFACTURER, SUPPLIER), `status`, `parentId`, `currency`, `timezone`, `createdAt`, `version`.
- `UserAccount`: `id`, `tenantId`, `email`, `displayName`, `status` (`INVITED`, `ACTIVE`, `SUSPENDED`), `idpSubject`, `tokenVersion`, `lastLoginAt`. `idpSubject` es el claim `sub` del JWT; `tokenVersion` es el claim `tv` y se compara en cada petición (WF-12): al revocar acceso se incrementa y los tokens ya emitidos dejan de servir.
- `Role`, `Permission`, `RolePermission`, `UserRole`.
- `AccessPolicy`: reglas de autorización por tenant, rol, recurso y atributo.
- `ApiCredential`: client id, hash de secreto, scopes, expiración.

**Invariantes:**

- Un usuario pertenece a un tenant; su acceso a otro tenant requiere membresía explícita.
- Un reseller no puede leer precios, órdenes ni clientes de otro reseller.
- Un rol no puede incluir permisos de otro tenant.
- Un secreto nunca se guarda en claro ni se devuelve por API.

**Eventos:** `TenantProvisioned`, `UserInvited`, `RoleAssigned`, `AccessRevoked`.

### 4.2 Red comercial: fabricantes, proveedores y clientes

#### Manufacturer

- `Manufacturer`: `id`, `code`, `legalName`, `brandName`, `status`, `country`, `website`.
- `ManufacturerProgram`: `id`, `manufacturerId`, `code`, `name`, `tier`, `validFrom`, `validTo`.
- `ManufacturerAuthorization`: `id`, `manufacturerId`, `partnerId`, `authorizationType`, `territory`, `segment`, `status`, `validFrom`, `validTo`.
- `Certification`: `id`, `partnerId`, `manufacturerId`, `code`, `status`, `validFrom`, `validTo`.

**Invariantes:**

- Un partner no puede comprar productos de un fabricante si no tiene autorización vigente para el territorio/segmento.
- Una certificación vencida no habilita una venta que la requiera.
- Un fabricante no ve información comercial de otro fabricante.

#### Supplier

- `Supplier`: `id`, `tenantId`, `legalName`, `type` (MANUFACTURER, DISTRIBUTOR, LOGISTICS, SERVICE), `status`, `country`, `taxId`.
- `SupplierProduct`: `supplierId`, `skuId`, `supplierSku`, `unitCost`, `currency`, `leadTimeDays`, `minimumQuantity`, `status`.
- `SupplierPurchaseOrder`: `id`, `supplierId`, `orderId`, `status`, `currency`, `total`, `requestedDate`, `externalRef`.

**Invariantes:**

- El costo del proveedor no se expone al reseller.
- Una PO a proveedor no se confirma si el proveedor está inactivo.
- El lead time comprometido debe quedar registrado con fecha de cálculo.

#### Partner y EndCustomer

- `Partner`: `id`, `tenantId`, `code`, `legalName`, `tradeName`, `type` (RESELLER, VAR, ISV, SI), `tier`, `status`, `parentId`, `country`, `territory`, `segment`, `creditLimit`, `creditCurrency`, `paymentTerms`, `riskStatus`.
- `PartnerContact`: `id`, `partnerId`, `name`, `email`, `phone`, `role`.
- `PartnerAddress`: `id`, `partnerId`, `type` (FISCAL, SHIPPING), `line1`, `city`, `region`, `country`, `postalCode`.
- `EndCustomer`: `id`, `tenantId`, `resellerId`, `legalName`, `taxId`, `segment`, `country`, `status`.
- `PartnerCertification`: ver `Certification`.
- `CreditAccount`: `id`, `tenantId`, `partnerId`, `currency`, `limitAmount`, `reservedAmount`, `consumedAmount`, `version`. Es el libro local del cupo: `available = limitAmount − reservedAmount − consumedAmount`; `reservedAmount` son las órdenes confirmadas aún no facturadas y `consumedAmount` es la cartera facturada impaga. El límite se reconcilia a diario con el ERP (`05` §2.6, `06` WF-27); la vista de lectura `credit_exposure` proyecta `reservedAmount + consumedAmount` y no se usa para decidir.

**Invariantes:**

- El `Partner` es el comprador y el sujeto de crédito.
- El `EndCustomer` pertenece a un reseller; no se comparte entre resellers.
- Un partner bloqueado por crédito o riesgo no puede confirmar órdenes.
- La dirección fiscal no se modifica retroactivamente en una orden ya emitida.

### 4.3 Contratos

**Agregado:** `Contract`

- `Contract`: `id`, `tenantId`, `partnerId`, `manufacturerId`, `code`, `type` (FRAMEWORK, PROMOTION, ENTERPRISE, GOVERNMENT), `status`, `currency`, `validFrom`, `validTo`, `paymentTerms`, `creditLimit`, `autoRenew`, `version`.
- `ContractRule`: `id`, `contractId`, `ruleType` (DISCOUNT, PRICE_LIST, PAYMENT_TERM, COMMITMENT, TERRITORY), `scope`, `valueJson`, `priority`, `stackable`.
- `ContractCommitment`: `id`, `contractId`, `periodStart`, `periodEnd`, `minimumQuantity`, `minimumAmount`, `currency`, `consumedQuantity`, `consumedAmount`, `status`.

**Invariantes:**

- Un contrato vencido no aplica descuentos ni condiciones.
- Las reglas tienen prioridad y no pueden generar un precio negativo.
- Un compromiso consume cantidad/monto de forma acumulativa y auditable.
- La moneda del contrato debe coincidir con la moneda de la cotización o existir una regla de conversión.

### 4.4 Catálogo, productos y SKU

**Agregado:** `Product` (con `Sku` como entidad)

- `Catalog`: `id`, `tenantId`, `name`, `status`, `defaultCurrency`, `defaultLocale`.
- `Category`: `id`, `catalogId`, `parentId`, `name`, `path`, `status`.
- `Product`: `id`, `catalogId`, `manufacturerId`, `categoryId`, `type` (HARDWARE, SOFTWARE, CLOUD, SERVICE), `name`, `description`, `status`, `publishedAt`.
- `Sku`: `id`, `productId`, `skuCode`, `name`, `uom`, `status`, `taxCategory`, `licenseType`, `termMonths`, `attributes`.
- `ProductAttribute`: `id`, `productId`, `name`, `type`, `unit`, `filterable`.
- `SkuAttributeValue`: `skuId`, `attributeId`, `value`, `normalizedValue`.
- `Bundle`: `id`, `productId`, `name`, `status`; `BundleItem`: `bundleId`, `skuId`, `quantity`.
- `ProductDocument`: `id`, `productId`, `type` (DATASHEET, MANUAL, POLICY, CERTIFICATE), `url`, `version`, `validFrom`.
- `ProductEquivalence`: `id`, `skuId`, `equivalentSkuId`, `type` (ALTERNATIVE, UPGRADE, ACCESSORY).

**Invariantes:**

- Un SKU pertenece a un solo producto y fabricante.
- Un producto publicado no puede quedar sin al menos un SKU activo.
- Un bundle no puede incluirse a sí mismo, directa o indirectamente.
- Los atributos de búsqueda deben estar normalizados; el precio no vive aquí.

**Eventos:** `ProductPublished`, `SkuCreated`, `SkuUpdated`, `ProductArchived`.

### 4.5 Pricing Engine y descuentos

**Agregado:** `PriceList`

- `PriceList`: `id`, `tenantId`, `manufacturerId`, `contractId`, `name`, `currency`, `partnerTier`, `isPublic`, `validFrom`, `validTo`, `status`, `version`. Resolución de lista (`05` §4.2): contrato vigente del partner y fabricante → lista por `partnerTier` → lista pública (`isPublic`).
- `PriceListItem`: `id`, `priceListId`, `skuId`, `listPrice`, `minimumQuantity`, `termMonths`, `priceBasis` (PER_UNIT, PER_SEAT, PER_TERM), `priority`.
- `PriceRule`: `id`, `priceListId`, `ruleType` (VOLUME, PARTNER_TIER, PROMOTION, CONTRACT, DEAL), `scope` (SKU, PRODUCT, CATEGORY, MANUFACTURER), `scopeRef`, `conditionsJson`, `adjustmentType` (PERCENT, FIXED), `value`, `priority`, `stackable`, `validFrom`, `validTo`. El desempate por prioridad usa la especificidad `SKU > PRODUCT > CATEGORY > MANUFACTURER`.
- `PriceCalculation`: `id`, `tenantId`, `partnerId`, `skuId`, `quantity`, `termMonths`, `currency`, `basePrice`, `discountTotal`, `finalPrice`, `breakdownJson`, `priceListVersion`, `calculatedAt`, `validUntil`, `inputsHash`.
- `Promotion`: `id`, `tenantId`, `manufacturerId`, `code`, `name`, `type`, `validFrom`, `validTo`, `status`, `conditionsJson`, `benefitJson`, `stackable`.
- `DiscountPolicy`: `id`, `tenantId`, `manufacturerId`, `partnerTier`, `maxPercent`, `requiresApprovalAbove`, `status`.
- `DiscountRequest`: `id`, `quoteId`, `quoteVersionId`, `requestedBy`, `requestedPercent`, `reason`, `status`, `approverId`, `decidedAt`.

**Invariantes:**

- El precio final nunca es negativo.
- Un descuento no puede superar el tope de la política sin aprobación.
- Las reglas no apilables no se combinan con otras del mismo scope.
- Un `PriceCalculation` es inmutable y guarda la versión de la lista y el desglose.
- `PriceCalculation` es **anterior a impuestos**: guarda precio base, descuentos y precio final sin IVA. El impuesto se calcula al construir la `QuoteVersion`, la orden o la factura con la tasa vigente y se congela en `QuoteLine.taxRate`/`taxAmount`, `SalesOrderLine.taxRate`/`taxAmount` e `InvoiceLine.taxRate`/`taxAmount`.
- El precio de un SKU de suscripción incluye término y cantidad de asientos; no se calcula solo por unidad.
- La IA no modifica precios ni descuentos; solo consulta el cálculo y lo explica.

**Eventos:** `PriceListPublished`, `PriceCalculated`, `DiscountRequested`, `DiscountApproved`, `DiscountRejected`.

### 4.6 Inventario y disponibilidad

**Agregado:** `InventoryNode`

- `InventoryNode`: `id`, `tenantId`, `type` (WAREHOUSE, DROP_SHIP, MANUFACTURER, VIRTUAL), `name`, `country`, `status`.
- `StockItem`: `id`, `nodeId`, `skuId`, `onHand`, `reserved`, `allocated`, `safetyStock`, `availableToPromise`, `version`.
- `StockMovement`: `id`, `stockItemId`, `type` (IN, OUT, RESERVE, RELEASE, ADJUST, RETURN), `quantity`, `referenceType`, `referenceId`, `occurredAt`.
- `StockReservation`: `id`, `stockItemId`, `orderId`, `orderLineId`, `quantity`, `status` (HELD, CONFIRMED, RELEASED, EXPIRED), `expiresAt`.
- `AvailabilityPromise`: `id`, `skuId`, `nodeId`, `atp`, `leadTimeDays`, `backorderAllowed`, `source`, `observedAt`.

**Invariantes:**

- `onHand >= reserved + allocated + safetyStock` o se genera backorder explícito.
- **Semántica de contadores:** `reserved` es la cantidad retenida por reservas `HELD`; `allocated` es la cantidad comprometida por reservas `CONFIRMED` aún no despachadas. `ATP = onHand − reserved − allocated − safetyStock`.
- **Transiciones de contadores:** reservar suma `reserved`; confirmar la reserva resta `reserved` y suma `allocated`; liberar una `HELD` resta `reserved`; liberar una `CONFIRMED` resta `allocated`; despachar resta `allocated` y `onHand` con movimiento `OUT`; una reserva `HELD` vencida pasa a `EXPIRED` y resta `reserved`.
- Un backorder se resuelve cuando llega stock: Inventory reserva y confirma la línea y publica `InventoryReserved`; Ordering, dueño de `SalesOrder`, la pasa `BACKORDER → ALLOCATED`; si no hay stock, sigue en `BACKORDER`.
- Una reserva no puede superar el ATP del nodo.
- Una reserva expirada se libera y genera evento.
- El ATP siempre tiene `observedAt` y `source`; no se muestra stock “en tiempo real” sin esa evidencia.
- Para cloud, la “disponibilidad” es capacidad/entitlement, no stock físico.

**Eventos:** `InventoryReserved`, `InventoryReleased`, `AvailabilityChanged`, `BackorderCreated`.

### 4.7 Carrito y cotizaciones

**Agregado:** `Cart`

- `Cart`: `id`, `tenantId`, `partnerId`, `endCustomerId`, `currency`, `status`, `expiresAt`, `version`.
- `CartLine`: `id`, `cartId`, `skuId`, `quantity`, `termMonths`, `priceCalculationId`, `status`.

**Agregado:** `Quote`

- `Quote`: `id`, `tenantId`, `partnerId`, `endCustomerId`, `currency`, `status`, `currentVersion`, `createdBy`. `status` es la proyección del estado de la versión vigente; la fuente de verdad de cada transición es `QuoteVersion.status` y `quote_transition`. La vigencia vive solo en `QuoteVersion.validUntil`.
- `QuoteVersion`: `id`, `quoteId`, `versionNumber`, `status`, `subtotal`, `discountTotal`, `taxTotal`, `total`, `validUntil`, `snapshotHash`, `createdAt`. `validUntil = min(priceCalculation.validUntil, taxRate.validTo)`.
- `QuoteLine`: `id`, `quoteVersionId`, `skuId`, `quantity`, `termMonths`, `unitPrice`, `discountPercent`, `discountAmount`, `taxRate`, `taxAmount`, `total`, `priceCalculationId`, `availabilitySnapshotId`.
- `QuoteApproval`: `id`, `quoteId`, `quoteVersionId`, `approverId`, `status`, `reason`, `decidedAt`. Es el **historial** de cada decisión (aprobado o rechazado) sobre una versión y pertenece a **Sales**. La solicitud pendiente y su unicidad viven en `DiscountRequest` (pricing): `UNIQUE (quote_version_id) WHERE status = 'APPROVED'`, con `approver_id <> requested_by`.
- **Aprobación de descuento:** `DiscountService` (pricing) llama en la misma transacción al puerto público `QuoteApprovalPort` de Sales; Sales escribe `quote_approval` y las transiciones. Aprobar crea una **versión nueva N+1** recalculada con el descuento aprobado en `APPROVED`, marca N como `SUPERSEDED` y registra `QuoteApproval(APPROVED)` sobre N. Rechazar deja N en `REJECTED` y registra `QuoteApproval(REJECTED)`. Pricing nunca escribe tablas de cotización.

**Invariantes:**

- Una versión de cotización es inmutable.
- Si cambia precio, cantidad, término o condición, se crea una nueva versión.
- Una cotización `SENT` no se edita; se versiona.
- Un descuento fuera de política no se aplica sin aprobación.
- La cotización no reserva cupo de crédito de forma permanente.
- La cotización puede convertirse una sola vez en orden por versión aceptada (idempotencia).

**Estados:** `DRAFT → PENDING_APPROVAL → APPROVED → SENT → ACCEPTED → CONVERTED`; alternos `REJECTED`, `EXPIRED`, `SUPERSEDED`, `CANCELLED`.

**Eventos:** `QuoteCreated`, `QuoteVersioned`, `QuoteApproved`, `QuoteSent`, `QuoteAccepted`, `QuoteExpired`, `QuoteConverted`.

### 4.8 Órdenes de compra y Order Management

**Agregado:** `SalesOrder`

- `SalesOrder`: `id`, `tenantId`, `partnerId`, `endCustomerId`, `quoteId`, `quoteVersionId`, `customerPoId`, `status`, `currency`, `subtotal`, `discountTotal`, `taxTotal`, `total`, `fxRate`, `fxRateDate`, `fxSource`, `creditStatus`, `idempotencyKey`, `version`.
- `SalesOrderLine`: `id`, `orderId`, `skuId`, `quantity`, `termMonths`, `unitPrice`, `discountAmount`, `taxRate`, `taxAmount`, `total`, `reservationId`, `status`.
- `PurchaseOrder`: `id`, `tenantId`, `partnerId`, `type` (CUSTOMER, SUPPLIER), `poNumber`, `supplierId`, `status`, `currency`, `total`, `requestedDate`, `externalRef`.
- `OrderFulfillment`: `id`, `orderId`, `type` (STOCK, DROP_SHIP, PROVISIONING), `supplierId`, `inventoryNodeId`, `shipmentId`, `status`.
- `OrderStatusHistory`: `id`, `orderId`, `fromStatus`, `toStatus`, `reason`, `actorId`, `occurredAt`.

**Invariantes:**

- La orden no se confirma si el crédito está bloqueado o el ATP no está reservado.
- La orden congela precio, moneda, impuestos, tasa de cambio y condiciones al confirmarse; `fxRate`/`fxRateDate`/`fxSource` se capturan si la moneda del partner difiere de la del contrato y la factura reutiliza la tasa de la orden.
- El cupo de crédito se **reserva** en `confirmOrder`, se **consume** al emitir la factura y se **libera** al cancelar o acreditar; el detalle del libro de cupo está en `06` WF-27.
- Una orden puede tener múltiples fulfillments; una línea puede ser parcial.
- Cancelar una orden libera reservas y cupo; si ya hay factura, requiere nota crédito.
- El `idempotencyKey` evita órdenes duplicadas por reintento.
- La PO del cliente es un documento de referencia; no reemplaza la orden interna.

**Estados:** `DRAFT → PENDING_VALIDATION → CONFIRMED → ALLOCATED → PARTIALLY_FULFILLED → FULFILLED → INVOICED → CLOSED`; alternos `ON_HOLD`, `BACKORDER`, `CANCELLED`, `RETURNED`.

**Eventos:** `OrderDraftCreated` (al crear la orden en `DRAFT`), `OrderPlaced` (al pasar a `PENDING_VALIDATION` en `submit`), `OrderConfirmed`, `OrderAllocated`, `OrderPartiallyFulfilled`, `OrderFulfilled`, `OrderCancelled`, `PurchaseOrderIssued`.

### 4.9 Facturación

**Agregado:** `Invoice`

- `Invoice`: `id`, `tenantId`, `sourceType` (ORDER, SUBSCRIPTION, SEAT_CHANGE, RENEWAL), `sourceId`, `orderId` (nullable), `subscriptionId` (nullable), `seatChangeId` (nullable), `renewalId` (nullable), `partnerId`, `invoiceNumber`, `status`, `currency`, `subtotal`, `taxTotal`, `roundingTotal`, `total`, `fxRate`, `fxRateDate`, `fxSource`, `issuedAt`, `dueAt`, `externalRef`, `version`.
- `InvoiceLine`: `id`, `invoiceId`, `orderLineId`, `description`, `quantity`, `unitPrice`, `taxRate`, `taxAmount`, `roundingAdjustment`, `total`.
- `CreditNote`: `id`, `tenantId`, `invoiceId`, `reason`, `amount`, `currency`, `status`, `issuedAt`.
- `PaymentAllocation`: `id`, `invoiceId`, `paymentReference`, `amount`, `allocatedAt`.

**Invariantes:**

- El marketplace no es el libro mayor; la factura fiscal se emite en ERP/proveedor certificado.
- Una factura emitida no se modifica; se corrige con nota crédito.
- La suma de líneas debe cuadrar con subtotal, impuestos y total.
- Una factura en moneda distinta requiere tipo de cambio y regla de redondeo registrados.
- No se factura una orden no confirmada ni una línea no cumplida, salvo regla explícita.
- Una factura tiene **un solo origen** (`ORDER`, `SUBSCRIPTION`, `SEAT_CHANGE` o `RENEWAL`), con `UNIQUE (tenant_id, source_type, source_id)`; la factura de suscripción, la de cambio de asientos y la de renovación usan el mismo agregado `Invoice` y se emiten al recibir `SubscriptionActivated`, `SeatChanged` y `RenewalCompleted` (WF-31/32/34/35/36).

**Estados:** `DRAFT → ISSUED → PARTIALLY_PAID → PAID`; alternos `OVERDUE`, `VOID`, `CREDITED`.

**Eventos:** `InvoiceIssued`, `InvoiceOverdue`, `CreditNoteIssued`. `PaymentReceived` no lo produce Billing: lo produce `Integration (ERP)` al recibir el pago y Billing lo consume para aplicar `PaymentAllocation`.

### 4.10 Suscripciones y renovaciones

**Agregado:** `Subscription`

- `Subscription`: `id`, `tenantId`, `partnerId`, `endCustomerId`, `skuId`, `quantity`, `termMonths`, `startDate`, `endDate`, `autoRenew`, `status`, `manufacturerSubscriptionId`, `priceCalculationId`, `version`.
- `SeatChange`: `id`, `subscriptionId`, `effectiveDate`, `delta`, `quantityAfter`, `prorationAmount`, `status`.
- `Entitlement`: `id`, `subscriptionId`, `manufacturerEntitlementId`, `seats`, `status`, `activatedAt`, `expiresAt`.
- `Renewal`: `id`, `subscriptionId`, `dueDate`, `status`, `quoteId`, `orderId`, `initiatedAt`, `completedAt`.
- `Commitment`: ver `ContractCommitment` (E2, dueño del compromiso trienal y su monto mínimo); `CommitmentConsumption` (E10) es el libro de consumo por periodo que lo referencia; el compromiso no se duplica.

**Invariantes:**

- La cantidad de asientos no puede ser negativa.
- Un cambio de asiento tiene fecha efectiva y cálculo de prorrateo.
- Una renovación no se completa si el pago/crédito no está aprobado.
- La cancelación solo es válida dentro de la ventana permitida por el fabricante/contrato.
- El entitlement debe reconciliarse con el fabricante; una diferencia emite `ReconciliationMismatch` con evidencia.
- Activar exige un `Entitlement` con `seats = quantity`: una diferencia de asientos bloquea la activación.
- Si el aprovisionamiento falla tras agotar los reintentos (5 por defecto) la suscripción pasa a `PROVISIONING_FAILED`; desde ahí solo se reintenta o se cancela, y no se factura hasta `ACTIVE`.
- La factura inicial se emite al recibir `SubscriptionActivated`; los cambios de asientos emiten factura (delta positivo) o nota crédito (delta negativo) con el importe prorrateado; la renovación emite su factura al completarse. Billing es el único que emite estos documentos.
- Un compromiso trienal se monitorea aunque la facturación sea mensual.

**Estados:** `DRAFT → PROVISIONING → ACTIVE → PAST_DUE → SUSPENDED → CANCELLED/EXPIRED`, alterno `PROVISIONING_FAILED` (tras agotar reintentos: se reintenta o se cancela); renovación `SCHEDULED → QUOTED → PENDING_PAYMENT → RENEWED`, alternos `FAILED`, `LAPSED`.

**Eventos:** `SubscriptionActivated`, `SeatChanged`, `RenewalDue`, `RenewalQuoted`, `RenewalCompleted`, `SubscriptionCancelled`, `EntitlementReconciled`, `ProvisioningFailed`.

### 4.11 Logística

**Agregado:** `Shipment`

- `Shipment`: `id`, `tenantId`, `orderId`, `carrier`, `trackingNumber`, `status`, `shippedAt`, `deliveredAt`, `version`.
- `ShipmentLine`: `id`, `shipmentId`, `orderLineId`, `quantity`, `serialId`.
- `Serial`: `id`, `skuId`, `serialNumber`, `status`, `warehouseId`, `warrantyStart`, `warrantyEnd`, `activeShipmentId` (índice único parcial; se limpia al entregar o devolver).
- `TrackingEvent`: `id`, `shipmentId`, `code`, `description`, `occurredAt`, `source`.
- `ProofOfDelivery`: `id`, `shipmentId`, `receivedBy`, `documentUrl`, `deliveredAt`.
- `Rma`: `id`, `tenantId`, `orderId`, `serialId`, `reason`, `status`, `resolution`, `createdAt`.

**Invariantes:**

- Un serial no puede estar en dos envíos activos.
- No se entrega más cantidad que la despachada.
- Un RMA requiere orden, serial y evidencia.
- La entrega parcial actualiza la orden, no la cierra automáticamente.

**Estados:** `CREATED → PICKING → SHIPPED → IN_TRANSIT → DELIVERED`; alternos `FAILED`, `RETURNED`, `CANCELLED`.

### 4.12 Integraciones

**Agregado:** `IntegrationEndpoint`

- `IntegrationEndpoint`: `id`, `tenantId`, `system` (ERP, CRM, MANUFACTURER, LOGISTICS, BILLING), `name`, `baseUrl`, `authType`, `status`, `syncCheckpoint`.
- `OutboxEvent`: `id`, `tenantId`, `aggregateType`, `aggregateId`, `aggregateVersion`, `eventType`, `eventVersion`, `correlationId`, `causationId`, `payload`, `occurredAt`, `publishedAt`, `status`, `retryCount`, `nextAttemptAt`, `lastError`, `lockedUntil`.
- `InboxMessage`: `id`, `tenantId`, `messageId`, `consumer`, `receivedAt`, `processedAt`, `status`, `error`.
- `IdempotencyRecord`: `key`, `tenantId`, `operation`, `requestHash`, `responseStatus`, `responseBody`, `expiresAt`.
- `MappingRule`: `id`, `endpointId`, `sourceType`, `targetType`, `mappingJson`, `version`.

**Invariantes:**

- El outbox se escribe en la misma transacción que el cambio de negocio.
- Un evento se publica al menos una vez; el consumidor debe ser idempotente.
- Un mensaje fallido va a DLQ con contexto y se puede reprocesar.
- Los contratos externos se versionan; un cambio de mapping no rompe eventos históricos.
- La sincronización es reconciliable: siempre hay un checkpoint y una forma de comparar; una discrepancia emite `ReconciliationMismatch` con evidencia y queda en auditoría.
- El outbox registra estado, intentos, `nextAttemptAt` y bloqueo (`lockedUntil`) para que el relay sea reclamable tras un fallo.

### 4.13 Seguridad y auditoría

- `AccessPolicy`: `id`, `tenantId`, `role`, `resource`, `action`, `conditionJson`, `effect`.
- `AuditEvent`: `id`, `tenantId`, `sequence`, `hash`, `previousHash`, `actorId`, `action`, `resourceType`, `resourceId`, `beforeJson`, `afterJson`, `beforeHash`, `afterHash`, `ip`, `correlationId`, `occurredAt`. `sequence` es monótona por tenant y `hash` encadena `previousHash` según la fórmula de `05` §7.3; `beforeHash`/`afterHash` son la huella del antes/después redactado.
- `AuditChainHead`: `tenantId`, `lastSequence`, `lastHash`. Una fila por tenant; se actualiza con `FOR UPDATE` y un trigger solo permite avanzar `lastSequence` (no rebobinar).

**Invariantes:**

- Toda acción sensible genera `AuditEvent` con actor y correlación.
- Un actor no puede aprobar su propia excepción de precio.
- Los secretos se referencian por `secretRef`; nunca se persisten en claro.
- La auditoría es append-only; no se actualiza ni elimina desde la aplicación.

---

## 5. Relaciones principales

```text
Tenant 1 ── * Partner
Partner 1 ── * PartnerContact / PartnerAddress
Partner 1 ── * EndCustomer
Partner 1 ── * Contract
Manufacturer 1 ── * ManufacturerProgram
Manufacturer 1 ── * Product
Product 1 ── * Sku
Catalog 1 ── * Category
Category 1 ── * Product
PriceList 1 ── * PriceListItem
PriceList 1 ── * PriceRule
Sku 1 ── * PriceListItem
Sku 1 ── * StockItem
InventoryNode 1 ── * StockItem
StockItem 1 ── * StockReservation
Cart 1 ── * CartLine
Quote 1 ── * QuoteVersion
QuoteVersion 1 ── * QuoteLine
Quote 1 ── * QuoteApproval
QuoteVersion 1 ── 0..1 SalesOrder
SalesOrder 1 ── * SalesOrderLine
SalesOrder 1 ── * OrderFulfillment
SalesOrder 1 ── * Invoice
Invoice 1 ── * InvoiceLine
Subscription 1 ── * SeatChange
Subscription 1 ── * Entitlement
Subscription 1 ── * Renewal
SalesOrder 1 ── * Shipment
Shipment 1 ── * ShipmentLine
ShipmentLine 0..1 ── 1 Serial
```

---

## 6. Tablas núcleo y restricciones

> **Convención de esquema.** Toda tabla de negocio pertenece a un tenant: lleva `tenant_id NOT NULL` (también las hijas, desnormalizado) con FK compuesta `(tenant_id, ...)`, RLS `ENABLE/FORCE` y política `tenant_isolation`, y columnas `created_at`, `created_by`, `updated_at`, `updated_by`; las raíces de agregado llevan además `version`. Las columnas `tenant_id` se omiten en la tabla siguiente solo por brevedad. Son **datos de referencia globales**, de lectura para todos los tenants y escritura solo de plataforma: `tenant` (caso especial), `manufacturer`, `manufacturer_program`, `certification`, `currency_config`, `fx_rate` y `tax_rate`. Las FK entre contextos solo se permiten hacia agregados de referencia estables (`tenant`, `partner`, `manufacturer`); nunca hacia agregados transaccionales mutables (`quote`, `order`, `invoice`, `stock_item`, `subscription`).

| Tabla | Columnas clave | Restricciones / índices | Notas |
|---|---|---|---|
| `tenant` | `id`, `code`, `type`, `status`, `parent_id`, `currency`, `timezone` | `unique(code)` | Base de aislamiento |
| `user_account` | `id`, `tenant_id`, `email`, `idp_subject`, `status`, `token_version` | `unique(tenant_id, email)` | No guardar contraseña si hay IdP; `token_version` invalida tokens |
| `role`, `permission`, `user_role` | `tenant_id`, `code`, `resource`, `action` | `unique(tenant_id, code)` | RBAC |
| `manufacturer` | `id`, `code`, `legal_name`, `status` | `unique(code)` | Referencia global de plataforma (lectura para tenants) |
| `manufacturer_program` | `id`, `manufacturer_id`, `code`, `tier`, `valid_from`, `valid_to` | Índice por fabricante/fecha | |
| `partner` | `id`, `tenant_id`, `code`, `type`, `tier`, `credit_limit`, `credit_currency`, `status` | `unique(tenant_id, code)` | Cliente del marketplace |
| `end_customer` | `id`, `tenant_id`, `reseller_id`, `legal_name`, `tax_id`, `segment` | Índice por reseller | No compartir entre resellers |
| `contract` | `id`, `tenant_id`, `partner_id`, `manufacturer_id`, `currency`, `valid_from`, `valid_to` | Índice por partner/fecha | |
| `contract_rule` | `id`, `contract_id`, `rule_type`, `priority`, `value_json` | `unique(contract_id, rule_type, priority)` | Reglas versionadas |
| `product` | `id`, `tenant_id`, `catalog_id`, `manufacturer_id`, `category_id`, `type`, `status`, `published_at` | Índice por fabricante/categoría | V1 ya trae `category_id` y `description`; `catalog_id` y `published_at` se añaden en V7 (WF-09/WF-10) |
| `sku` | `id`, `tenant_id`, `product_id`, `sku_code`, `uom`, `status`, `term_months` | `unique(tenant_id, sku_code)`; `unique(tenant_id, id)` | `tenant_id` desnormalizado y backfilleado en V3 para poder aplicar RLS (WF-04) |
| `sku_attribute_value` | `sku_id`, `attribute_id`, `normalized_value` | `unique(sku_id, attribute_id)` | Búsqueda |
| `price_list` | `id`, `tenant_id`, `manufacturer_id`, `contract_id`, `name`, `currency`, `partner_tier`, `is_public`, `valid_from`, `valid_to`, `status`, `version` | Índice por fabricante/fecha | Precedencia contrato → tier → pública (`05` §4.2) |
| `price_list_item` | `id`, `tenant_id`, `price_list_id`, `sku_id`, `list_price`, `minimum_quantity`, `term_months` | `unique(price_list_id, sku_id, minimum_quantity, term_months)` | `numeric(19,4)`; `tenant_id` desnormalizado en V3 para RLS (WF-04) |
| `price_rule` | `id`, `price_list_id`, `rule_type`, `scope`, `scope_ref`, `priority`, `conditions_json`, `adjustment_type`, `value`, `stackable` | Índice por lista/prioridad | Especificidad SKU > PRODUCT > CATEGORY > MANUFACTURER (WF-16) |
| `price_calculation` | `id`, `tenant_id`, `partner_id`, `sku_id`, `quantity`, `term_months`, `currency`, `final_price`, `breakdown_json`, `valid_until` | Índice por partner/sku/fecha | Inmutable |
| `promotion` | `id`, `tenant_id`, `manufacturer_id`, `code`, `valid_from`, `valid_to` | `unique(tenant_id, code)` | |
| `discount_policy` | `id`, `tenant_id`, `manufacturer_id`, `partner_tier`, `max_percent`, `requires_approval_above` | Índice por tenant/fabricante | |
| `discount_request` | `id`, `quote_id`, `quote_version_id`, `status`, `requested_by`, `approver_id`, `requested_percent`, `decided_at` | Índice único parcial `(quote_version_id) WHERE status = 'APPROVED'`; `CHECK (approver_id <> requested_by)` | Único registro de la aprobación de descuento (WF-17) |
| `inventory_node` | `id`, `tenant_id`, `type`, `country`, `status` | Índice por tenant | |
| `stock_item` | `id`, `tenant_id`, `node_id`, `sku_id`, `on_hand`, `reserved`, `allocated`, `safety_stock`, `version` | `unique(node_id, sku_id)`; `CHECK (on_hand >= 0 AND reserved >= 0 AND allocated >= 0 AND safety_stock >= 0 AND on_hand >= reserved + allocated + safety_stock)` | Bloqueo optimista + `UPDATE` condicional (WF-19/WF-20); el ATP es derivado (`on_hand − reserved − allocated − safety_stock`), no una columna mutable |
| `stock_reservation` | `id`, `tenant_id`, `stock_item_id`, `order_id`, `order_line_id`, `quantity`, `status`, `expires_at` | Índice por order/status; `UNIQUE (order_line_id) WHERE status IN ('HELD','CONFIRMED')` | Una línea no puede tener dos reservas activas (`05` §2.3/§3.2, WF-20) |
| `availability_promise` | `id`, `sku_id`, `node_id`, `atp`, `lead_time_days`, `source`, `observed_at` | Índice por sku/fecha | |
| `cart` | `id`, `tenant_id`, `partner_id`, `currency`, `status`, `expires_at` | Índice por partner/status | |
| `cart_line` | `id`, `cart_id`, `sku_id`, `quantity`, `term_months`, `price_calculation_id` | Check `quantity > 0` | |
| `quote` | `id`, `tenant_id`, `partner_id`, `currency`, `status`, `current_version` | Índice por partner/status | `status` es proyección de la versión vigente; la vigencia está en `quote_version.valid_until` |
| `quote_version` | `id`, `quote_id`, `version_number`, `status`, `subtotal`, `discount_total`, `tax_total`, `total`, `valid_until` | `unique(quote_id, version_number)` | Inmutable; `valid_until = min(price_calculation.valid_until, tax_rate.valid_to)` |
| `quote_line` | `id`, `quote_version_id`, `sku_id`, `quantity`, `unit_price`, `discount_amount`, `tax_rate`, `tax_amount`, `total` | Check `quantity > 0` | |
| `quote_approval` | `id`, `quote_id`, `quote_version_id`, `approver_id`, `status`, `reason` | Índice por quote/status | Historial de decisiones; dueño Sales (`05` §2.4) |
| `quote_transition` | `id`, `tenant_id`, `quote_id`, `quote_version_id`, `from_status`, `to_status`, `reason`, `actor_id`, `occurred_at` | Índice por quote/fecha | Append-only; una fila por transición (WF-23) |
| `purchase_order` | `id`, `tenant_id`, `partner_id`, `type`, `po_number`, `status`, `currency`, `total` | `unique(tenant_id, type, po_number)` | Cliente/proveedor |
| `sales_order` | `id`, `tenant_id`, `partner_id`, `quote_id`, `quote_version_id`, `status`, `currency`, `subtotal`, `discount_total`, `tax_total`, `total`, `fx_rate`, `fx_rate_date`, `fx_source`, `credit_status`, `idempotency_key`, `version` | `unique(tenant_id, idempotency_key)`; `UNIQUE (tenant_id, quote_version_id) WHERE quote_version_id IS NOT NULL` | Bloqueo optimista; una orden por versión de cotización (P-02); la tasa se congela al confirmar |
| `sales_order_line` | `id`, `order_id`, `sku_id`, `quantity`, `term_months`, `unit_price`, `discount_amount`, `tax_rate`, `tax_amount`, `total`, `reservation_id`, `delivered_quantity`, `status` | Check `quantity > 0`; `delivered_quantity` entre 0 y `quantity` (WF-38, `V17`) | |
| `order_fulfillment` | `id`, `order_id`, `type`, `supplier_id`, `inventory_node_id`, `shipment_id`, `status` | Índice por order/status | |
| `order_status_history` | `id`, `order_id`, `from_status`, `to_status`, `actor_id`, `occurred_at` | Append-only | Auditoría de estado |
| `invoice` | `id`, `tenant_id`, `source_type`, `source_id`, `order_id`, `subscription_id`, `seat_change_id`, `renewal_id`, `invoice_number`, `status`, `currency`, `subtotal`, `tax_total`, `rounding_total`, `total`, `fx_rate`, `fx_rate_date`, `fx_source`, `issued_at`, `due_at`, `external_ref`, `version` | `unique(tenant_id, invoice_number)`; `UNIQUE (tenant_id, source_type, source_id)`; `CHECK` de origen único | Factura fiscal en ERP; `sum(line.total) = total` (P-05); una factura por origen (orden, suscripción, cambio de asientos o renovación) |
| `credit_note` | `id`, `tenant_id`, `invoice_id`, `amount`, `currency`, `status` | Índice por invoice | |
| `payment_allocation` | `id`, `tenant_id`, `invoice_id`, `payment_reference`, `amount`, `allocated_at` | `unique(tenant_id, payment_reference)`; índice por invoice | Un pago por referencia externa (`05` §3.2, WF-33) |
| `subscription` | `id`, `tenant_id`, `partner_id`, `sku_id`, `quantity`, `term_months`, `start_date`, `end_date`, `auto_renew`, `status` | Check `quantity >= 0` | |
| `seat_change` | `id`, `tenant_id`, `subscription_id`, `seat_change_id`, `effective_date`, `delta`, `quantity_after`, `proration_amount`, `status` | `unique(tenant_id, subscription_id, seat_change_id)`; índice por suscripción/fecha | `seat_change_id` es la clave de idempotencia del cliente (05 §2.4) |
| `entitlement` | `id`, `tenant_id`, `subscription_id`, `manufacturer_entitlement_id`, `seats`, `status`, `expires_at` | `unique(tenant_id, manufacturer_entitlement_id)` | |
| `renewal` | `id`, `subscription_id`, `due_date`, `status`, `quote_id`, `order_id` | `unique(subscription_id, due_date)`; índice por due_date/status | Una renovación por suscripción y periodo (`05` §3.2, WF-36) |
| `credit_account` | `id`, `tenant_id`, `partner_id`, `currency`, `limit_amount`, `reserved_amount`, `consumed_amount`, `version` | `unique(tenant_id, partner_id, currency)`; `CHECK (limit_amount >= 0 AND reserved_amount >= 0 AND consumed_amount >= 0)` | Libro local del cupo (`05` §2.6, P-17); lectura `credit_exposure = reserved_amount + consumed_amount` |
| `contract_commitment` | `id`, `tenant_id`, `contract_id`, `period_start`, `period_end`, `minimum_quantity`, `minimum_amount`, `consumed_quantity`, `consumed_amount`, `status` | Índice por contrato/periodo | Dueño único del compromiso trienal (E2) |
| `commitment_consumption` | `id`, `tenant_id`, `commitment_id`, `period_start`, `period_end`, `quantity`, `amount` | `unique(commitment_id, period_start)` | Libro de consumo por periodo (E10) |
| `shipment` | `id`, `tenant_id`, `order_id`, `carrier`, `tracking_number`, `status` | Índice por order/tracking | |
| `serial` | `id`, `tenant_id`, `sku_id`, `serial_number`, `status`, `warehouse_id`, `active_shipment_id` | `unique(tenant_id, serial_number)`; `UNIQUE (active_shipment_id)` (se limpia al entregar o devolver) | Un serial no puede estar en dos envíos activos (WF-38) |
| `outbox_event` | `id`, `tenant_id`, `aggregate_type`, `aggregate_id`, `aggregate_version`, `event_type`, `event_version`, `correlation_id`, `causation_id`, `payload`, `occurred_at`, `published_at`, `status`, `retry_count`, `next_attempt_at`, `last_error`, `locked_until` | Índice `(status, next_attempt_at, created_at)`; índice `(aggregate_id, aggregate_version)` | Transactional outbox; reclamado con `FOR UPDATE SKIP LOCKED` y orden por agregado (WF-03, WF-30) |
| `audit_event` | `id`, `tenant_id`, `sequence`, `hash`, `previous_hash`, `actor_id`, `action`, `resource_type`, `resource_id`, `before_json`, `after_json`, `before_hash`, `after_hash`, `ip`, `correlation_id`, `occurred_at` | `unique(tenant_id, sequence)`; índice `(tenant_id, occurred_at DESC)` | Append-only; cadena de hash por tenant (`05` §7.3); trigger rechaza `UPDATE`/`DELETE` |
| `audit_chain_head` | `tenant_id`, `last_sequence`, `last_hash` | PK `tenant_id`; trigger solo permite avanzar `last_sequence` | Cabeza de la cadena por tenant (WF-14) |
| `inbox_message` | `id`, `tenant_id`, `message_id`, `consumer`, `processed_at`, `status` | `unique(consumer, message_id)` | Deduplicación |
| `idempotency_record` | `key`, `tenant_id`, `operation`, `request_hash`, `response_status`, `response_body`, `expires_at` | `unique(tenant_id, key)` | |

---

## 7. Áreas de estado y transiciones

| Agregado | Estados principales | Transiciones prohibidas |
|---|---|---|
| `QuoteVersion` | DRAFT, PENDING_APPROVAL, APPROVED, SENT, ACCEPTED, REJECTED, EXPIRED, SUPERSEDED, CONVERTED, CANCELLED | Editar una versión `SENT`; convertir una `EXPIRED`; convertir dos veces |
| `SalesOrder` | DRAFT, PENDING_VALIDATION, CONFIRMED, ALLOCATED, PARTIALLY_FULFILLED, FULFILLED, INVOICED, CLOSED, ON_HOLD, BACKORDER, CANCELLED, RETURNED | Confirmar sin crédito/ATP; cancelar una orden facturada sin nota crédito |
| `Subscription` | DRAFT, PROVISIONING, ACTIVE, PAST_DUE, SUSPENDED, CANCELLED, EXPIRED, PROVISIONING_FAILED | Activar sin entitlement o con asientos distintos; cancelar fuera de ventana |
| `Renewal` | SCHEDULED, QUOTED, PENDING_PAYMENT, RENEWED, FAILED, LAPSED | Renovar sin pago/crédito; renovar dos veces el mismo periodo |
| `Invoice` | DRAFT, ISSUED, PARTIALLY_PAID, PAID, OVERDUE, VOID, CREDITED | Modificar una factura emitida; emitir sin líneas |
| `Shipment` | CREATED, PICKING, SHIPPED, IN_TRANSIT, DELIVERED, FAILED, RETURNED, CANCELLED | Entregar más de lo despachado; reenviar un serial ya activo |
| `StockReservation` | HELD, CONFIRMED, RELEASED, EXPIRED | Confirmar una reserva expirada; reservar más que ATP |
| `Contract` | DRAFT, ACTIVE, SUSPENDED, EXPIRED, TERMINATED | Activar sin reglas ni firmas; reactivar un contrato terminado |
| `Cart` | ACTIVE, EXPIRED, CONVERTED | Añadir o recalcular líneas en un carrito `EXPIRED` o `CONVERTED` |
| `DiscountRequest` | PENDING_APPROVAL, APPROVED, REJECTED | Decidir dos veces; aprobar sin permiso `discount:approve` |
| `Rma` | REQUESTED, APPROVED, RECEIVED, CREDITED, CLOSED, REJECTED | Recibir sin aprobar; cerrar sin resolución |

---

## 8. Eventos de dominio

| Evento | Productor | Consumidores típicos |
|---|---|---|
| `TenantProvisioned` | Platform | Identity, Audit, Billing |
| `UserInvited` | Identity | Audit, Notification |
| `RoleAssigned` | Identity | Audit |
| `AccessRevoked` | Identity | Audit, Notification |
| `PartnerOnboarded` | Network | Pricing, Credit, CRM, Audit |
| `CreditLimitChanged` | Network | Ordering, Billing, Audit |
| `ProductPublished` | Catalog | Search, Pricing, AI Copilot |
| `SkuCreated` | Catalog | Pricing, Inventory, Manufacturer integration |
| `PriceListPublished` | Pricing | Quote, Cart, AI Copilot |
| `PriceCalculated` | Pricing | Quote, AI Copilot |
| `DiscountRequested` | Pricing | Approvals, Notification |
| `DiscountApproved` | Pricing | Quote, Audit |
| `QuoteCreated` | Sales | CRM, AI Copilot |
| `QuoteVersioned` | Sales | CRM, Notification |
| `QuoteApproved` | Sales | Ordering, CRM |
| `QuoteAccepted` | Sales | Ordering, CRM |
| `OrderDraftCreated` | Ordering | Audit |
| `OrderPlaced` | Ordering | ERP, CRM, Inventory, Billing, Audit |
| `OrderConfirmed` | Ordering | Inventory, Fulfillment, Billing |
| `OrderAllocated` | Ordering | Fulfillment, Notification |
| `OrderCancelled` | Ordering | Inventory, Billing, ERP |
| `InventoryReserved` | Inventory | Ordering |
| `InventoryReleased` | Inventory | Ordering, Billing |
| `InvoiceIssued` | Billing | Ordering, CRM, Audit |
| `SubscriptionActivated` | Subscriptions | Billing, CRM, Entitlement, Audit |
| `SeatChanged` | Subscriptions | Billing, Manufacturer integration |
| `RenewalDue` | Subscriptions | CRM, Sales, Notification |
| `RenewalCompleted` | Subscriptions | Billing, CRM, Audit |
| `ProvisioningFailed` | Subscriptions | Billing, Operations, CRM, Audit |
| `ReconciliationMismatch` | Integration | Operations, Audit |
| `ShipmentDispatched` | Logistics | Ordering, CRM, Notification |
| `ShipmentDelivered` | Logistics | Ordering, Billing, Audit |
| `RmaRequested` | Logistics | Ordering, Billing, CRM |
| `IntegrationSyncFailed` | Integration | Operations, DLQ, Audit |
| `TenantSuspended` | Platform | Identity, Ordering, Billing, Audit |
| `ManufacturerRegistered` | Network | Catalog, Audit |
| `AuthorizationGranted` | Network | Catalog, Pricing, Audit |
| `AuthorizationRevoked` | Network | Catalog, Pricing, Audit |
| `SupplierDeactivated` | Network | Ordering, Integration, Audit |
| `PartnerRegistered` | Network | Pricing, Credit, CRM, Audit |
| `PartnerBlocked` | Network | Ordering, Billing, CRM, Audit |
| `CatalogCreated` | Catalog | Audit |
| `CategoryCreated` | Catalog | Search, Audit |
| `ContractSigned` | Network | Pricing, Audit |
| `ContractActivated` | Network | Pricing, CRM, Audit |
| `ContractExpired` | Network | Pricing, Audit |
| `SkuUpdated` | Catalog | Pricing, Inventory, AI Copilot |
| `ProductArchived` | Catalog | Pricing, Sales, AI Copilot |
| `DiscountRejected` | Pricing | Quote, Audit |
| `AvailabilityChanged` | Inventory | Sales, AI Copilot, Audit |
| `BackorderCreated` | Inventory | Ordering, CRM |
| `CartExpired` | Sales | Audit |
| `QuoteSent` | Sales | CRM, Notification |
| `QuoteRejected` | Sales | CRM, Audit |
| `QuoteExpired` | Sales | CRM, Audit |
| `QuoteConverted` | Sales | Ordering, CRM, Audit |
| `OrderPartiallyFulfilled` | Ordering | Billing, CRM |
| `OrderFulfilled` | Ordering | Billing, CRM |
| `PurchaseOrderIssued` | Ordering | Integration, Supplier |
| `CreditLimitExceeded` | Ordering | CRM, Billing, Audit |
| `InvoiceOverdue` | Billing | CRM, Finance, Audit |
| `CreditNoteIssued` | Billing | ERP, Ordering, Audit |
| `PaymentReceived` | Integration (ERP) | Billing, Ordering, CRM, Audit |
| `SubscriptionCancelled` | Subscriptions | Billing, CRM, Audit |
| `RenewalQuoted` | Subscriptions | CRM, Sales |
| `RenewalLapsed` | Subscriptions | CRM, Billing, Audit |
| `EntitlementReconciled` | Subscriptions | Operations, Audit |
| `ProvisioningRequested` | Subscriptions | Integration |
| `EntitlementReceived` | Integration | Subscriptions |
| `StockSnapshotReceived` | Integration (ERP) | Inventory |
| `RmaCompleted` | Logistics | Ordering, Billing, Audit |
| `AiRecommendationGenerated` | AI Copilot | Audit, Analytics (no cambia transacciones) |

> **Nombres canónicos.** Este catálogo es la fuente de verdad: `ShipmentDispatched` (no `ShipmentShipped`) y `RmaRequested` / `RmaCompleted` (no `RmaCreated`). Cada evento publicado se declara además como esquema versionado en `docs/events/<evento>.v1.json` (WF-40). Si un paquete necesita un evento nuevo, lo agrega aquí en el mismo cambio.

---

## 9. Superficie de API

> El **portal web** (`11_frontend_portal.md`) consume esta superficie a través de un BFF-lite: no tiene endpoints propios ni lógica de negocio; todo el contrato es el de esta sección.

### Convenciones

- Base: `/api/v1`.
- Autenticación: OAuth2 / JWT; scopes por recurso.
- Tenant: derivado del token y validado contra el recurso; nunca confiar en un `tenantId` del body.
- Paginación: listados de negocio con `page`, `size`, `sort` y respuesta `content/page/size/totalElements/totalPages/first/last` (`PageResponse`); listados append-only o de alto volumen (`audit-events`, `outbox`, `dlq`, `stock-movements`) con cursor opaco `cursor` + `limit` y `nextCursor`. Cada endpoint declara una sola modalidad.
- Concurrencia: `ETag` / `If-Match` en recursos mutables.
- Idempotencia: `Idempotency-Key` obligatorio en `POST` de órdenes, conversión de cotización, borradores de cotización, suscripciones, cambios de asientos, renovaciones, notas crédito y pagos (matriz completa en `05` §3.1).
- Errores: RFC 9457 `application/problem+json` con `type`, `title`, `status`, `detail`, `code`, `correlationId`.
- OpenAPI 3.1 como contrato; pruebas de contrato en CI.

### Recursos principales

| Recurso | Endpoints clave | Notas |
|---|---|---|
| Tenants | `GET/POST /tenants`, `GET /tenants/{id}` | Solo administración autorizada. El listado `GET /tenants` está retirado en el código por RLS y vuelve en WF-12 junto con `suspend`/`reactivate` |
| Partners | `GET/POST /partners`, `GET /partners/{id}`, `POST /partners/{id}/credit-checks` | Reseller como cliente |
| End customers | `GET/POST /partners/{id}/end-customers` | Aislados por reseller |
| Manufacturers | `GET/POST /manufacturers`, `GET /manufacturers/{id}/programs` | |
| Suppliers | `GET/POST /suppliers`, `GET /suppliers/{id}/products` | Costos protegidos |
| Contracts | `GET/POST /contracts`, `POST /contracts/{id}/activate` | Reglas y compromisos |
| Catalog | `GET /catalog/categories`, `GET /catalog/products`, `GET /catalog/products/{id}` | Búsqueda y filtros |
| SKUs | `GET /skus`, `GET /skus/{id}`, `POST /skus` | Atributos normalizados |
| Pricing | `POST /pricing/calculations`, `GET /pricing/calculations/{id}`, `GET /pricing/calculations/{id}/explain` | Cálculo explicable e inmutable (WF-15) |
| Discounts | `POST /discount-requests`, `POST /discount-requests/{id}/approve`, `POST /discount-requests/{id}/reject` | Segregación de funciones; la aprobación crea una versión nueva vía Sales |
| Inventory | `GET /availability/{skuId}`, `POST /inventory/reservations`, `DELETE /inventory/reservations/{id}` | ATP con timestamp (WF-21) |
| Carts | `POST /carts`, `POST /carts/{id}/lines`, `GET /carts/{id}` | Expiración |
| Quotes | `POST /quotes` (desde carrito), `POST /quotes/{id}/versions`, `POST /quotes/{id}/send`, `POST /quotes/{id}/versions/{n}/accept`, `POST /quotes/{id}/versions/{n}/convert`, `POST /quotes/{id}/versions/{n}/reject`, `POST /quotes/{id}/cancel`, `POST /quotes/drafts` | Versiones inmutables; la aprobación de descuento vive en `discount-requests`; `POST /quotes/drafts` exige `X-Confirm-Draft` |
| Orders | `POST /orders`, `GET /orders/{id}`, `POST /orders/{id}/confirm`, `POST /orders/{id}/allocate`, `POST /orders/{id}/cancel` | Idempotencia |
| Purchase orders | `GET/POST /purchase-orders` | Cliente/proveedor |
| Invoices | `GET /invoices`, `GET /invoices/{id}`, `POST /invoices/{id}/credit-notes`, `POST /invoices/{id}/payments` | Factura fiscal en ERP; pagos y notas crédito con `Idempotency-Key` |
| Subscriptions | `POST /subscriptions`, `POST /subscriptions/{id}/seat-changes`, `POST /subscriptions/{id}/cancel`, `POST /subscriptions/{id}/renewals` | Prorrateo; `Idempotency-Key` y `seatChangeId` en cambios de asientos |
| Renewals | `GET /renewals/due`, `POST /renewals/{id}/quote`, `POST /renewals/{id}/confirm`, `POST /renewals/{id}/complete` | `confirm` aplica pago/crédito y es idempotente |
| Logistics | `GET /shipments`, `POST /shipments`, `POST /shipments/{id}/tracking` | Seriales/POD |
| Integrations | `GET /integrations/endpoints`, `POST /integrations/outbox/{id}/replay`, `GET /integrations/dlq`, `POST /integrations/dlq/{id}/replay` | Operación; replay con rol y justificación auditada |
| Audit | `GET /audit-events`, `POST /audit/verify` | Solo lectura, filtrada por tenant; `verify` recalcula la cadena |
| Copilot | `POST /copilot/chat` | Solo tools de lectura; `draft_quote` no persiste |

### Ejemplo de cálculo de precio

```http
POST /api/v1/pricing/calculations
Authorization: Bearer <token>
Content-Type: application/json

{
  "partnerId": "partner-123",
  "skuId": "sku-50-laptop",
  "quantity": 50,
  "termMonths": null,
  "currency": "COP",
  "effectiveDate": "2026-12-23"
}
```

Respuesta:

```json
{
  "calculationId": "pc-789",
  "skuId": "sku-50-laptop",
  "quantity": 50,
  "currency": "COP",
  "basePrice": 4250000.00,
  "discountTotal": 255000.00,
  "finalUnitPrice": 3995000.00,
  "finalTotal": 199750000.00,
  "breakdown": [
    {"rule": "PARTNER_TIER", "priority": 10, "type": "PERCENT", "value": 6.0, "amount": 255000.00}
  ],
  "priceListVersion": "pl-2026-12-v3",
  "calculatedAt": "2026-12-23T15:10:00-05:00",
  "validUntil": "2026-12-24T23:59:59-05:00"
}
```

> El ejemplo es ilustrativo: 50 portátiles de un SKU con lista de 4.250.000 COP, descuento de nivel de partner del 6 % (255.000) y precio unitario final de 3.995.000 COP, dentro del techo de 4.000.000 del caso guía. El 6 % está por debajo del umbral de aprobación (10 % en `06` WF-17): si lo superara, solo la parte automática se aplicaría y el excedente quedaría en un `DiscountRequest` `PENDING_APPROVAL` sin aplicar. Los valores reales salen siempre de listas y reglas configuradas; nunca de una respuesta generada por IA.

---

## 10. Estrategia de persistencia

| Dato | Almacén propuesto | Razón |
|---|---|---|
| Tenants, partners, contratos, catálogo, pricing, quotes, órdenes, suscripciones | PostgreSQL | Transacciones, integridad, consultas relacionales |
| Búsqueda de catálogo y documentos | PostgreSQL full-text al inicio; OpenSearch/Elasticsearch si escala | Evitar complejidad prematura |
| Caché de catálogo/precio | Redis si hay evidencia de cuello de botella | No usar por moda |
| Documentos y manuales | S3/Azure Blob/GCS + metadata en PostgreSQL | Binarios fuera de la BD |
| Eventos | Outbox en PostgreSQL → Kafka | Consistencia transaccional |
| Idempotencia | PostgreSQL; Redis si se necesita TTL rápido | Auditable y simple |
| Auditoría | Tabla append-only; exportación a SIEM | Evidencia |
| Embeddings/RAG | pgvector al inicio; vector DB dedicada si escala | Menos infraestructura |
| DynamoDB / MongoDB | Solo si un caso de acceso o volumen lo justifica | No duplicar la fuente transaccional |

**Decisión:** PostgreSQL como fuente transaccional del marketplace. El ERP sigue siendo dueño de la contabilidad, cartera y factura fiscal; el CRM sigue siendo dueño de la pipeline comercial.

---

## 11. Fases de implementación

Las fases ordenan el alcance; la ejecución (etapas E1–E14, paquetes WF-01…WF-51, gates y sesiones) está en `06_plan_implementacion_detallado.md`.

| Fase | Etapas | Qué entra | Migraciones |
|---|---|---|---|
| 1 — Fundaciones comerciales | E1–E4 | Tenant/identidad/auditoría, Manufacturer, Supplier, Partner, EndCustomer, Contract, Catalog, Product, Sku, atributos, bundles, outbox transversal | `V1` (existente) → `V8` |
| 2 — Motor transaccional | E5–E8 | Pricing Engine, descuentos y aprobaciones, InventoryNode/StockItem/Reservation/Availability, Cart, Quote/QuoteVersion/Approval, SalesOrder, PurchaseOrder, Fulfillment, idempotencia HTTP, outbox + relay + inbox | `V9` → `V14` |
| 3 — Ingresos recurrentes y cumplimiento | E9–E12 | Invoice, CreditNote, PaymentAllocation, Subscription, SeatChange, Entitlement, Renewal, CommitmentConsumption, Shipment, Serial, POD, RMA, IntegrationEndpoint/Outbound/DLQ, ERP/CRM/fabricante | `V15` → `V18` |
| 4 — Inteligencia y operación | E13–E14 | AI Sales Copilot: tools, RAG, MCP, evaluación; observabilidad, Docker, CI/CD, Kubernetes, respaldo, runbooks | — |

> Las pruebas de invariantes y concurrencia no son una fase: son el DoD de cada paquete (`06` §3.2). La seguridad (OAuth2/JWT, RBAC/ABAC, secretos) se construye en E4, antes de Pricing y Órdenes, y se endurece en E14.

---

## 12. Cómo defender este modelo

1. **No es un CRUD gigante:** cada contexto protege sus invariantes y tiene dueño de datos.
2. **No es microservicios por moda:** es un monolito modular con fronteras extraíbles cuando haya razón.
3. **El alcance es completo:** los 24 módulos están en el mapa; las fases solo ordenan la construcción.
4. **La IA está subordinada al dominio:** consulta tools; no calcula precios, stock, crédito ni estados.
5. **La integración es parte del producto:** outbox, idempotencia, DLQ y reconciliación no son “extras”.
6. **La seguridad es estructural:** tenant, rol, atributo, auditoría y segregación de funciones.

---

## 13. Estado actual y siguiente paso

El proyecto `marketplace-core` está creado con:

- Java 17 + Spring Boot 3.5.16 + Maven.
- PostgreSQL 18 + Flyway: `V1` (núcleo), `V2` (robustez transversal), `V3` (RLS de catálogo), `V14` (orden) y `V14_1` (relay del outbox); `V4`–`V18` son la secuencia planificada de E2–E12 (`06` §5–§7).
- H2 solo para la prueba de contexto; las pruebas de integración usan PostgreSQL real.
- Implementado: `tenancy` (tenant + RLS), `ordering` (`SalesOrder` con máquina de estados, bloqueo optimista y reintento), `shared` (`Money`, `ErrorCode`, RFC 9457, correlación, outbox/inbox/idempotencia), `audit` (entidad), `catalog`, `network`, `pricing` (agregados básicos) e `integration` (relay del outbox, sweeper, replay, publicación Kafka/logging, inbox) — WF-01, WF-02, WF-03, WF-04, WF-26, WF-29 y WF-30 en código.
- **106 pruebas en verde** (0 fallos, 0 omitidas): 98 del Corte A (R1 + WF-26 + WF-29) y 8 unitarias nuevas de WF-30. La prueba de integración PostgreSQL de relay/sweeper/inbox/replay de WF-30 está pendiente.
- `docs/api/openapi.json` con 7 operaciones.

**Siguiente bloque:** cerrar la prueba de integración de WF-30 (los 8 criterios de `06` WF-30); el primer commit ya existe (línea base del 24-dic-2026). Después, E4 → E2 → E3 según `06` §4–§8.

La regla se mantiene: **ningún agregado se implementa sin invariantes y pruebas**. Si un módulo aún no tiene modelo, no se empieza por el controller.
