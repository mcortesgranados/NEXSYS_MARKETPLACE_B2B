# Módulo 5 — Diseño robusto: contratos verificables
## Consistencia, dinero, compensaciones, aislamiento y operación

> **Qué es este documento.** «Robusto» no es un adjetivo: es una lista de propiedades que se pueden probar. Aquí cada promesa del marketplace se convierte en un contrato con regla, mecanismo, evidencia y prueba. Lo que no se puede verificar no se afirma. Este documento cierra los huecos que `02` y `03` dejaban abiertos (concurrencia, redondeo, prorrateo, compensaciones, multi-tenancy, operación) y ajusta el modelo donde hacía falta: un estado nuevo en `Subscription` (`PROVISIONING_FAILED`), dos eventos (`ProvisioningFailed`, `ReconciliationMismatch`) y campos de control en `Invoice`, `InvoiceLine`, `PriceCalculation` y `OutboxEvent`.

**Estado honesto.** Esto es un diseño de nivel de contrato: reglas cerradas y verificables. En código hay **106 pruebas verdes** (0 fallos, 0 omitidas) sobre `Money`, RFC 9457, idempotencia HTTP, outbox/inbox, `SalesOrder` (WF-26/WF-29), RLS y el relay/sweeper/replay de WF-30; las pruebas de integración PostgreSQL del relay y del inbox están pendientes. Los mecanismos restantes tienen su prueba definida en §10 para que la implementación se mida contra el contrato, no contra la intención.

> **Revisión de coherencia 24-dic (segunda pasada).** Se fijó un único dueño de la aprobación de descuento (`DiscountRequest`; `quote_approval` es historial), `draft_quote` no persiste, el catálogo de error se declara abierto y con `PRECONDITION_FAILED`, las tablas hijas llevan `tenant_id` desnormalizado para RLS (V3/V12), la fórmula de hash de auditoría es la de §7.3 y el SLO de confirmación de orden es p95 < 2 s (`06` WF-50 se alineó a este número).
>
> **Revisión de diseño 24-dic (tercera pasada).** Se cerraron las decisiones de propiedad de cotización (Sales dueño; pricing llama a `QuoteApprovalPort`), el sobre de eventos (`correlationId`, `causationId`, `aggregateVersion` y orden por agregado), la contabilidad de stock (`reserved`/`allocated`), el libro de cupo (`P-17`), la facturación de suscripciones (origen de `Invoice`), el congelamiento de FX/impuesto, la convención de esquema (tenant vs referencia global), la matriz de idempotencia y el orden WF-29 → WF-25/WF-26. Detalle en §11 y en `06` §11.3.
>
> **Fix pack de coherencia 24-dic-2026 (cuarta pasada, cierre de la auditoría).** El job `expire-reservations` deja la reserva en `EXPIRED` (§2.3, §5.3); `ETag`/`If-Match` se aplica desde el primer recurso versionado que lo exponga (WF-23, WF-26), no como requisito global (§2.2); la transición `BACKORDER → ALLOCATED` la hace Ordering al consumir `InventoryReserved` (§2.3); la paginación distingue offset y cursor (§7.4); se añaden a §5.3 los jobs `expire-carts`, `reconcile-stock`, `reconcile-credit` y `reconcile-invoices-erp`.

---

## 1. Qué significa robusto: las 17 propiedades

| ID | Propiedad | Mecanismo principal | Verificación |
|---|---|---|---|
| P-01 | Ninguna orden confirmada se pierde ni queda sin propagar | Outbox en la misma transacción + relay + reconciliación | Prueba de rollback y de relay caído (§10) |
| P-02 | Ningún reintento duplica efectos | `Idempotency-Key`, restricciones únicas, inbox | Prueba concurrente de doble `POST` (§3, §10) |
| P-03 | Ningún SKU se sobrevende | `UPDATE` condicional + `CHECK` + índice único parcial | Prueba de dos hilos sobre el último ATP (§2.3) |
| P-04 | Ninguna transición ilegal persiste | Máquina de estados + guardas + versión | Pruebas por agregado (§5) |
| P-05 | El dinero cuadra al centavo | Reglas de redondeo por moneda, residuo trazado | Pruebas basadas en propiedades (§4.6) |
| P-06 | El mismo insumo con la misma versión da el mismo precio | Cálculo determinista con `inputsHash` y desglose | Prueba de replay de `PriceCalculation` (§4.2) |
| P-07 | Ningún tenant lee ni escribe datos de otro | RLS + contexto de tenant + filtro en repositorio | `TenantIsolationTest` por endpoint (§7.1) |
| P-08 | Toda acción sensible es reconstruible e íntegra | `AuditEvent` append-only con cadena de hash | Verificador diario de cadena (§7.3) |
| P-09 | Un fallo externo no pierde ni duplica | Timeouts, reintentos idempotentes, DLQ, replay, reconciliación | Inyección de fallos (§10) |
| P-10 | Toda suscripción ACTIVE tiene el entitlement vendido | Activación condicionada + reconciliación diaria | Prueba de asientos distintos y de revocación (§5.2, §6.3) |
| P-11 | Ninguna reserva queda huérfana | Barrido de expiración cada 60 s, con `SKIP LOCKED` | Prueba de reserva vencida (§5.3) |
| P-12 | Todo cambio de esquema es desplegable sin ventana rota | Expand/contract en tres pasos, compatible hacia atrás | Prueba de migración limpia y de versión anterior (§8) |
| P-13 | La IA no escribe ni decide el dominio | Tools de solo lectura + `draft_quote` que **no persiste** + confirmación humana explícita para crear el borrador | Golden set + revisión de trazas (§7.5) |
| P-14 | Toda anomalía se detecta sola | SLI con alerta o reconciliación programada | Pruebas de alerta en staging (§9) |
| P-15 | El sistema vuelve a un estado conocido | PITR, respaldo verificado, runbooks, canary | Simulacro de restauración (§9.3) |
| P-16 | Cada contrato tiene una prueba que falla si se viola | Gates de CI por nivel | Pipeline bloqueante (§10) |
| P-17 | Ninguna orden confirma por encima del cupo disponible | Libro de cupo `reserve/consume/release` con `UPDATE` condicional y `CHECK` | Prueba de dos órdenes por el último cupo (§2.6, §10) |

La regla de interpretación: si una propiedad no se cumple, el sistema debe quedar en un **estado conocido y reconciliable**, nunca en un estado incierto y silencioso. Un fallo tolerado se registra, se alerta y se puede reparar.

---

## 2. Concurrencia y consistencia

### 2.1 Regla del agregado y de la transacción

- Una transacción puede tocar varios agregados del monolito, pero **cada agregado se modifica solo a través de su servicio de dominio**, y cada raíz tiene `version` (JPA `@Version`) que se incrementa en cada cambio.
- Nunca se escribe el estado de otro agregado con un `UPDATE` directo desde otro contexto, ni se «roba» un dato de otra tabla para decidir: se consulta el servicio público del contexto dueño dentro de la misma transacción, o se reacciona a su evento.
- **Caso de referencia (aprobación de descuento):** Sales es dueño de `Quote`, `QuoteVersion`, `QuoteLine`, `QuoteApproval` y `quote_transition`; pricing es dueño de `DiscountPolicy`, `Promotion` y `DiscountRequest`. `approveDiscount`/`rejectDiscount` viven en pricing y llaman a `QuoteApprovalPort` de Sales en la misma transacción; pricing nunca escribe tablas de cotización. Una prueba ArchUnit/contrato prohíbe SQL o JPA contra tablas de otro contexto.
- Toda escritura de decisión (precio, ATP, cupo, estado) se hace en la misma transacción que crea el hecho de negocio. Los efectos hacia fuera (ERP, fabricante, notificaciones) van por `OutboxEvent` después del commit.
- Las lecturas de decisión (validar cupo, ATP, vigencia de precio) se hacen dentro de la transacción que escribe; las lecturas de pantalla pueden ir a réplica con lag declarado, salvo «leer lo que acabo de escribir», que va al primario.

### 2.2 Conflicto de versión: política única de reintentos

| Nivel | Disparador | Acción | Límite |
|---|---|---|---|
| Comando HTTP idempotente | `OptimisticLockingFailureException` o `UPDATE` condicional con 0 filas | Releer y reevaluar el caso de uso completo (no reintentar la escritura a ciegas) | 3 intentos, backoff 20 / 60 / 150 ms + jitter; luego `409 CONCURRENT_MODIFICATION` con `Retry-After: 1` |
| Comando no idempotente | Igual | No se reintenta | `409` inmediato |
| Consumidor de evento | Excepción de negocio o técnica | Reintento del mensaje completo, con el mismo `messageId` | 5 intentos, backoff 1 s / 5 s / 30 s / 2 min / 10 min; luego DLQ |
| Relay de outbox | Kafka no confirma | Reclamo del mismo evento (misma clave de partición) | 10 intentos; luego estado `FAILED` y alerta; replay manual |
| Llamada externa | Timeout o 5xx | Solo verbos idempotentes, con la misma clave de idempotencia | 2 reintentos; circuit breaker (§3.4) |

La API expone la versión como `ETag`. En `PATCH`/`PUT` de recursos versionados, `If-Match` es obligatorio; si no coincide → `412 PRECONDITION_FAILED`. Un conflicto de versión nunca se resuelve con «el último gana». Este contrato entra en vigor con el primer recurso mutable versionado que lo exponga (WF-23/WF-26) y se añade al DoD de cada recurso versionado nuevo; no es un requisito global de E1 ni de E2.

### 2.3 No sobreventa: la reserva es una operación condicional

La reserva no se calcula en memoria y luego se guarda. Es una única sentencia condicional atómica:

```sql
UPDATE stock_item
   SET reserved = reserved + :qty, version = version + 1
 WHERE id = :stockItemId AND tenant_id = :tenantId
   AND on_hand - reserved - allocated - safety_stock >= :qty;
```

- **0 filas actualizadas** → se intenta el siguiente nodo en orden determinista (nodo preferido → nodos alternos autorizados) → si ninguno tiene ATP, la línea queda en `BACKORDER` si `backorderAllowed`, o la orden pasa a `ON_HOLD` con motivo `INSUFFICIENT_ATP`.
- **Restricciones en base**: `CHECK (on_hand >= 0 AND reserved >= 0 AND allocated >= 0 AND safety_stock >= 0 AND on_hand >= reserved + allocated + safety_stock)` y un índice único parcial `stock_reservation (order_line_id) WHERE status IN ('HELD','CONFIRMED')`: una línea no puede tener dos reservas activas.
- **Confirmar** una reserva es también condicional: `UPDATE stock_reservation SET status = 'CONFIRMED' WHERE id = :id AND status = 'HELD' AND expires_at > now()`; en la misma transacción `stock_item` pasa la cantidad de `reserved` a `allocated` (`reserved = reserved - :qty, allocated = allocated + :qty`); 0 filas → `409 RESERVATION_EXPIRED`, la orden pasa a `ON_HOLD` o `BACKORDER`.
- **Contadores:** `reserved` es la cantidad de reservas `HELD`; `allocated` es la cantidad de reservas `CONFIRMED` aún no despachadas. Liberar una `HELD` resta `reserved`; liberar una `CONFIRMED` resta `allocated`; despachar resta `allocated` y `on_hand` con movimiento `OUT`. El `CHECK` de la fila impide que cualquier resta deje el contador negativo.
- **Expiración**: barrido cada 60 s con `SELECT … WHERE status = 'HELD' AND expires_at <= now() ORDER BY expires_at LIMIT 500 FOR UPDATE SKIP LOCKED`; cada reserva vencida pasa a `EXPIRED`, genera movimiento `RELEASE`, **resta** `reserved` y publica `InventoryReleased` con `reason = EXPIRED`.
- **Backorder:** si no hay ATP y `backorderAllowed`, la línea queda en `BACKORDER` y la orden puede confirmarse con esa línea; cuando llega stock, `BackorderService` (Inventory) reserva y confirma la línea (`HELD → CONFIRMED`) y publica `InventoryReserved`; **Ordering**, dueño de `SalesOrder`, la pasa `BACKORDER → ALLOCATED` al consumirlo (Inventory no escribe la orden). Si no llega stock, la orden sigue en `BACKORDER` o se cancela.
- **Multi-nodo**: el reparto se hace en orden determinista por prioridad de nodo y `stockItemId`, para que dos órdenes concurrentes no elijan rutas distintas de forma arbitraria.
- **Cloud**: el «stock» es capacidad de asientos; se protege con `version` en `Subscription` y la condición `quantity + :delta >= 0` (§2.4). La escasez de asientos se gestiona con entitlement del fabricante, no con `stock_item`.

### 2.4 Asientos y aprobaciones

- Cambio de asientos: `UPDATE subscription SET quantity = quantity + :delta, version = version + 1 WHERE id = :id AND quantity + :delta >= 0`; 0 filas → `409 SEAT_QUANTITY_NEGATIVE`. Un `SeatChange` es idempotente por `(subscription_id, seat_change_id)`: reintentar la misma petición no duplica el asiento ni el prorrateo.
- Aprobación de descuento: se aprueba sobre una `QuoteVersion` concreta; el registro de la solicitud y de su estado es `DiscountRequest` (contexto `pricing`), con índice único parcial `discount_request (quote_version_id) WHERE status = 'APPROVED'` → una segunda aprobación devuelve `409 ALREADY_DECIDED`. `approver_id <> requested_by` es regla de dominio **y** `CHECK` en base. `quote_approval` es el historial de decisiones y pertenece a Sales; pricing lo escribe solo a través de `QuoteApprovalPort` (§2.1). Aprobar crea una versión nueva `N+1` recalculada en `APPROVED` y marca `N` como `SUPERSEDED`; rechazar deja `N` en `REJECTED`.
- Convertir una cotización en orden: índice único `sales_order (tenant_id, quote_version_id) WHERE quote_version_id IS NOT NULL`. Con la misma `Idempotency-Key` se devuelve la orden existente; con otra clave se responde `409 QUOTE_ALREADY_CONVERTED` con el `orderId` existente.

### 2.5 Consistencia de lectura

- Dentro de la transacción: `READ COMMITTED`; las decisiones se toman con las filas bloqueadas o versionadas que se van a escribir.
- Listados y reportes: réplica de lectura con lag objetivo < 2 s y aviso en la respuesta (`X-Data-Staleness`); por `id` siempre se lee del primario.
- Los eventos se consumen en orden por agregado: el relay reclama en orden y **no reclama un evento si existe otro anterior del mismo `aggregateId` en `PENDING`, `PUBLISHING` o `FAILED`** (§3.3); un `FAILED` bloquea a los posteriores del mismo agregado hasta replay manual y alerta. La clave de partición `tenantId:aggregateId` preserva ese orden en Kafka. En proyecciones de estado, un `aggregateVersion` menor o igual a la última aplicada se descarta; los consumidores de hechos aplican por `eventId` (inbox).
- Caché: nunca es fuente de verdad. Si se usa (catálogo, precio), la clave incluye la versión de la lista o del cálculo y se invalida por evento (`PriceListPublished`, `ProductPublished`); una entrada ausente o vencida se recalcula en el dominio. Redis no es dependencia crítica de la confirmación de una orden.

### 2.6 Libro de cupo de crédito

- `credit_account` es un libro por `(tenant_id, partner_id, currency)` con `limit_amount`, `reserved_amount`, `consumed_amount` y `version`. `available = limit_amount − reserved_amount − consumed_amount`. `consumed_amount` es la cartera facturada impaga; `reserved_amount` son las órdenes confirmadas aún no facturadas. La vista `credit_exposure` es una proyección de lectura de ambos y no se usa para decidir.
- **Reservar** (confirmar orden): `UPDATE credit_account SET reserved_amount = reserved_amount + :total, version = version + 1 WHERE id = :id AND tenant_id = :tenantId AND limit_amount - reserved_amount - consumed_amount >= :total`. 0 filas → `409 CREDIT_LIMIT_EXCEEDED`.
- **Consumir** (emitir factura): `reserved_amount -= :total`, `consumed_amount += :total`, en la misma transacción que `InvoiceIssued`.
- **Liberar** (cancelar orden o nota crédito): si la orden no se facturó, `reserved_amount -= :total`; si se facturó o acreditó, `consumed_amount -= :total`.
- **Pagar** (`applyPayment`): `consumed_amount -= :amount`; un pago en exceso devuelve `422 OVERPAYMENT`.
- La moneda del documento debe ser la del `credit_account`; si no, `422 CREDIT_CURRENCY_MISMATCH`. El límite se reconcilia a diario con el ERP (§6.3); el libro local es la verdad para la concurrencia y el ERP la fuente del límite.

---

## 3. Idempotencia de extremo a extremo

### 3.1 Borde HTTP

- `Idempotency-Key` obligatorio en todo `POST` que crea o cambia efectos: crear orden (WF-26/29), convertir cotización (WF-25), crear borrador de cotización (WF-46), crear suscripción (WF-34), cambiar asientos (WF-34), confirmar renovación (WF-36), emitir nota crédito (WF-31), registrar pago (WF-33). Formato: `UUID` o `ULID`, 16–64 caracteres; el cliente lo genera y lo reutiliza en el reintento. Cada paquete anota `@Idempotent` en el endpoint y lo prueba.
- **Operaciones de plataforma sin tenant** (alta de `tenant`): no usan `idempotency_record` porque la clave primaria exige `tenant_id`; la idempotencia es natural por `tenant.code UNIQUE` y un reintento devuelve `409 CONFLICT` sin crear otro tenant.
- Tabla `idempotency_record` con clave primaria `(tenant_id, key)`, `operation`, `request_hash`, `status` (`IN_PROGRESS`, `COMPLETED`), `response_status`, `response_body`, `expires_at`. El registro se inserta **antes** de ejecutar el caso de uso, en la misma transacción que el efecto.
- El hash es `SHA-256` de: método + ruta + `tenant_id` + cuerpo JSON normalizado (claves ordenadas, sin espacios).

| Situación | Respuesta |
|---|---|
| Clave nueva | Se ejecuta; se guarda la respuesta y se devuelve |
| Misma clave, mismo hash, `COMPLETED` | Misma respuesta exacta (status, cuerpo, cabeceras) + `Idempotency-Replayed: true` |
| Misma clave, mismo hash, `IN_PROGRESS` | `409 IDEMPOTENCY_IN_PROGRESS` con `Retry-After: 1` |
| Misma clave, distinto hash | `422 IDEMPOTENCY_KEY_REUSED` (no se ejecuta nada) |
| Clave caducada (TTL 24 h) | Se trata como nueva; purga diaria |

### 3.2 Restricciones únicas: la última defensa

La idempotencia del borde puede fallar por una condición de carrera; la base no. Cada regla de unicidad del negocio es un índice, no solo una validación:

| Regla | Restricción |
|---|---|
| Una orden por versión de cotización | `UNIQUE (tenant_id, quote_version_id) WHERE quote_version_id IS NOT NULL` |
| Una factura por origen | `UNIQUE (tenant_id, source_type, source_id)`; `CHECK` de un solo origen (orden, suscripción, cambio de asientos o renovación) |
| Una renovación por suscripción y periodo | `UNIQUE (subscription_id, due_date)` |
| Un entitlement por id de fabricante | `UNIQUE (tenant_id, manufacturer_entitlement_id)` |
| Una reserva activa por línea | `UNIQUE (order_line_id) WHERE status IN ('HELD','CONFIRMED')` |
| Una aprobación por versión | `UNIQUE (quote_version_id) WHERE status = 'APPROVED'` |
| Un serial en un solo envío activo | `serial.active_shipment_id UNIQUE` (se limpia al entregar o devolver) |
| Número de factura | `UNIQUE (tenant_id, invoice_number)` |
| Un cambio de asientos por clave de cliente | `UNIQUE (tenant_id, subscription_id, seat_change_id)` |
| Un pago por referencia externa | `UNIQUE (tenant_id, payment_reference)` |

Cuando una restricción salta en un caso que la aplicación ya validó, el `DataIntegrityViolationException` se traduce a `409 CONFLICT` con el nombre lógico de la regla; nunca a un 500.

### 3.3 Outbox, relay e inbox

- `OutboxEvent`: `id` (también `eventId`), `tenantId`, `aggregateType`, `aggregateId`, `aggregateVersion`, `eventType`, `eventVersion`, `correlationId`, `causationId`, `payload`, `occurredAt`, `publishedAt`, `status`, `retryCount`, `nextAttemptAt`, `lastError`, `lockedUntil`. Índice por `(status, nextAttemptAt, created_at)` y `(aggregate_id, aggregate_version)`.
- El sobre publicado (`EventEnvelope`) lleva `eventId`, `tenantId`, `aggregateType`, `aggregateId`, `aggregateVersion`, `eventType`, `eventVersion`, `correlationId`, `causationId`, `occurredAt`, `payload` (ADR-10). `aggregateVersion` se incrementa por agregado en cada evento de dominio; `correlationId` es el de la petición/evento originador y `causationId` es el `eventId` del evento que causó el comando (nulo en una petición raíz).
- El relay reclama un lote con `FOR UPDATE SKIP LOCKED`, **en orden por agregado**: no reclama un evento si existe otro anterior del mismo `aggregateId` en `PENDING`, `PUBLISHING` o `FAILED`. Marca `PUBLISHING` con `lockedUntil = now() + 30 s`, publica en Kafka con clave `tenantId:aggregateId` y, al confirmar, marca `PUBLISHED` con `publishedAt`. Si el proceso muere entre «publicado» y «marcado», otro relay republica: el consumidor deduplica. Un `FAILED` bloquea a los eventos posteriores del mismo agregado hasta replay manual y alerta.
- Un evento con 10 intentos fallidos pasa a `FAILED` con `lastError`; se alerta y se puede reprocesar desde `POST /api/v1/integrations/outbox/{id}/replay` (con el mismo `eventId`).
- Inbox: `INSERT INTO inbox_message (consumer, message_id, …) ON CONFLICT DO NOTHING` en la misma transacción que el manejador; si no inserta fila, el mensaje ya se procesó y se confirma sin efecto. Guarda `processed_at`, `status`, `error`.
- Los consumidores comparan `eventVersion`: un `version` desconocido mayor va a DLQ (no se ignora en silencio).

### 3.4 Llamadas salientes

- Timeouts por adaptador: conexión 2 s, lectura 5 s, escritura 10 s. Solo se reintentan operaciones idempotentes y con la misma clave de idempotencia (por ejemplo `orderId` o `seatChangeId`).
- Circuit breaker por endpoint (umbral 50 % de fallos en 20 llamadas, apertura 30 s); mientras esté abierto, la operación queda en outbox y se reintenta; nunca se bloquea la confirmación local por una dependencia externa.
- Idempotencia hacia fuera: el ERP recibe `Idempotency-Key: {tenant}:{aggregateType}:{aggregateId}:{eventType}:{eventVersion}`; el fabricante recibe el `subscriptionId` o `seatChangeId` como clave de su entitlement.
- Se registra cada intento (intento, latencia, resultado) y se expone la métrica por endpoint (§9.1).

---

## 4. Dinero

### 4.1 Representación y redondeo

- `Money` es un objeto de valor inmutable con `BigDecimal` escala 4 y `RoundingMode.HALF_UP`, moneda obligatoria y rechazo de operaciones entre monedas distintas (ya implementado y probado).
- La API serializa el importe como cadena decimal (`"1234.56"`), nunca como número flotante. En JSON no hay `double` para dinero.
- **Redondeo solo en fronteras de moneda**: el precio unitario y los factores se conservan con 4 decimales; el importe de línea se redondea a la unidad menor de la moneda; el impuesto se calcula por línea sobre su base y se redondea; el total del documento es la suma de líneas ya redondeadas.
- Unidades menores según ISO 4217 (USD, COP, EUR: 2; JPY: 0), tabla `currency_config` versionada (se crea en `V11` con `fx_rate` y `tax_rate`, WF-18).
- Si la suma de líneas redondeadas difiere del cálculo directo del documento, la diferencia se asigna a la línea de mayor importe como `roundingAdjustment` y se registra `roundingTotal` en la factura. Invariantes verificadas: `sum(line.total) = invoice.total`, `invoice.total = subtotal − descuentos + impuestos`, `total >= 0`.

### 4.2 Precedencia del precio y del descuento

El orden es contractual, no implícito. `PriceCalculation.breakdownJson` registra cada paso con id de regla, base, tasa y resultado:

1. **Lista**: contrato vigente del partner y fabricante → si no hay, lista por tier; si no, lista pública. Siempre la versión vigente a la fecha de cálculo y con `validUntil` resultante.
2. **Precio base**: `PriceListItem` por SKU, cantidad, término y `priceBasis` (`PER_UNIT`, `PER_SEAT`, `PER_TERM`). Un SKU de suscripción exige término y asientos; nunca se calcula «solo por unidad».
3. **Reglas**: se filtran las vigentes y aplicables, se ordenan por prioridad ascendente y, a igual prioridad, por especificidad (SKU > producto > categoría > fabricante). Las reglas `stackable` se aplican en ese orden; cuando aparece una no apilable, se aplica y se detiene la pila de su mismo ámbito.
4. **Tope y aprobación**: `DiscountPolicy` del tier del partner. El descuento automático aplicado es el menor entre el solicitado y `requiresApprovalAbove`; el excedente se registra como `DiscountRequest` en `PENDING_APPROVAL` y **no se aplica** hasta su aprobación. `maxPercent` es un tope duro: superarlo devuelve `422 DISCOUNT_ABOVE_MAX`.
5. **Piso**: si la aritmética diera un valor negativo, el cálculo intermedio se hace con `BigDecimal` firmado, el precio final se limita a 0 y se marca `floorApplied = true`; la regla responsable se registra como error de configuración para revisión (una configuración que produce un precio negativo no es un caso válido de negocio). El `Money` del dominio rechaza importes negativos: el piso se evalúa **antes** de construir el `Money` final.
6. **Redondeo**: según §4.1.
7. **Persistencia**: `PriceCalculation` inmutable con `priceListVersion`, `breakdownJson`, `validUntil`, `calculatedAt` e `inputsHash`. Mismos insumos + misma versión de lista y reglas + misma fecha → mismo `inputsHash` y mismo `finalPrice`.

La IA no participa en este cálculo: consulta un `PriceCalculation` ya emitido y lo explica (doc 03 §7).

### 4.3 Prorrateo

- Zona horaria: los instantes se guardan en UTC; las fechas de negocio (vigencia, término, vencimiento, fecha efectiva) se interpretan en la zona del contrato y se normalizan a las 00:00.
- Convención **ACT/365**: `days = endDate − effectiveDate` (fecha final exclusiva, fecha efectiva normalizada a las 00:00 en la zona del contrato); `importeProrrateado = importeDelTermino × days / 365`, redondeado a la unidad menor con `HALF_UP`.
- Alta de asientos: se cobra el importe prorrateado de los días restantes por el delta de asientos. Baja: se emite nota crédito por el importe prorrateado no consumido.
- Upgrade de término (cambio de SKU a mitad de periodo): se cobra la diferencia entre el importe prorrateado del nuevo término y el ya prorrateado del anterior, nunca un segundo término completo.
- Renovación: término completo, **sin prorrateo**.
- Cancelación: solo dentro de la ventana del fabricante o del contrato; el reembolso se limita al importe no consumido. Fuera de ventana no hay crédito.
- El redondeo ocurre una vez por documento, no por cuota.
- **Documento:** el alta de suscripción emite una factura con `sourceType = SUBSCRIPTION` al recibir `SubscriptionActivated`; un delta positivo emite factura `SEAT_CHANGE`; un delta negativo emite nota crédito; la renovación emite factura `RENEWAL` al completarse. `Invoice` tiene un solo origen (`UNIQUE (tenant_id, source_type, source_id)`).

### 4.4 Moneda y tasa de cambio

- La moneda del documento es la del contrato; si el partner opera en otra moneda, se captura `fxRate`, `fxRateDate` y `fxSource` de una fuente autorizada en el momento de la confirmación.
- La tasa se congela en la orden (`sales_order.fx_rate`, `fx_rate_date`, `fx_source`); la factura usa la tasa de la orden y no se recalcula. Sin tasa disponible no se confirma: `422 FX_RATE_UNAVAILABLE`.
- Primero se convierte, después se redondea a la moneda del documento; la tasa se guarda con 6 decimales.

### 4.5 Impuestos

- El precio de lista y `PriceCalculation` son **sin impuestos**. Cada SKU tiene `taxCategory`; la tasa vigente se determina por país y segmento con vigencia (`validFrom`, `validTo`). Sin tasa vigente no se emite el documento (`422 TAX_RATE_UNAVAILABLE`).
- El impuesto se calcula por línea sobre su base imponible al construir la `QuoteVersion`, la orden o la factura; la tasa y el importe se congelan en `QuoteLine`/`SalesOrderLine`/`InvoiceLine` (`taxRate`, `taxAmount`). `QuoteVersion.validUntil = min(priceCalculation.validUntil, taxRate.validTo)`.
- El marketplace guarda el desglose y el número de factura; la factura fiscal se emite en el ERP o proveedor certificado.

### 4.6 Pruebas que protegen el dinero

- Propiedades: multiplicar y sumar no depende del orden; `finalPrice >= 0`; `total = subtotal − descuentos + impuestos`; 0 días prorrateados = 0; 365 días = término completo; alta y baja de un asiento el mismo día → delta 0; cambio de moneda con ida y vuelta a la misma tasa → importe redondeado estable.
- Ejemplos fijos (tabla de casos) para: tres líneas con fracciones y reparto del residuo; descuento que supera el tope; descuento que exige aprobación; lista vencida a la fecha de cálculo; SKU de suscripción con término y asientos.

---

## 5. Estados, guardas y trabajos programados

### 5.1 Regla de implementación

- `status` no se expone con setters. Cada raíz tiene `transitionTo(next, context)` con un mapa `from → Set<to>`; cualquier otra transición lanza `IllegalStateTransitionException`, que la API traduce a `409 ILLEGAL_STATE_TRANSITION` con `from`, `to` y `allowed` en el cuerpo.
- Cada transición escribe su registro de historial (cuando existe: `OrderStatusHistory`) y su evento de outbox en la misma transacción.
- El chequeo de estado y el de versión son atómicos con la escritura: se valida sobre la fila leída dentro de la transacción, no sobre una copia de la capa web.

### 5.2 Guardas por comando

| Comando | Guarda | Error si falla |
|---|---|---|
| `approveDiscount` | `DiscountRequest` en `PENDING_APPROVAL` (y su `QuoteVersion` en `PENDING_APPROVAL`), `approver ≠ requester`, `requestedPercent ≤ maxPercent` | `403 SELF_APPROVAL_FORBIDDEN`, `409 ALREADY_DECIDED` / `ILLEGAL_STATE_TRANSITION`, `422 DISCOUNT_ABOVE_MAX` |
| `convertQuote` | Versión `ACCEPTED`, no vencida, sin orden previa | `409 QUOTE_NOT_ACCEPTED`, `409 QUOTE_EXPIRED`, `409 QUOTE_ALREADY_CONVERTED` |
| `confirmOrder` | Crédito disponible + cada línea con reserva `HELD`/`CONFIRMED` o backorder autorizado | `409 CREDIT_LIMIT_EXCEEDED`, `409 INSUFFICIENT_ATP` |
| `activateSubscription` | `Entitlement` recibido y `seats = quantity` | `409 ENTITLEMENT_MISSING`, `409 ENTITLEMENT_MISMATCH` |
| `cancelSubscription` | Dentro de la ventana de cancelación | `409 CANCELLATION_WINDOW_CLOSED` |
| `cancelOrder` | Sin factura, o con nota crédito; reservas liberables | `409 ORDER_INVOICED`, `409 ORDER_ALREADY_SHIPPED` |
| `invoiceOrder` | Orden `FULFILLED` (o `PARTIALLY_FULFILLED` con regla de contrato) | `409 ORDER_NOT_FULFILLED` |
| `shipOrder` | Reserva confirmada y serial asignado | `409 SERIAL_NOT_ASSIGNED` |

### 5.3 Trabajos programados

| Job | Frecuencia | Lote | Reclamo | Efecto idempotente | Alerta si… |
|---|---|---|---|---|---|
| `expire-reservations` | 60 s | 500 | `FOR UPDATE SKIP LOCKED` | `EXPIRED` + `InventoryReleased(reason=EXPIRED)` | lag del barrido > 5 min |
| `expire-quotes` | 15 min | 500 | igual | `EXPIRED` si `validUntil` pasó | — |
| `renewal-due` | diario 06:00 | por suscripción | cursor | `RenewalDue` único por `(suscripción, dueDate, umbral)` | renovaciones sin cotizar > umbral |
| `invoice-overdue` | diario | 1000 | igual | `OVERDUE` si `dueAt < hoy` | cartera vencida |
| `reconcile-entitlements` | diario | 1000 | cursor | comparación y `ReconciliationMismatch` | cualquier discrepancia |
| `reconcile-orders-erp` | horaria | 500 | cursor | órdenes `CONFIRMED` sin `externalRef` > 30 min | cualquiera |
| `outbox-sweeper` | 30 s | 500 | `SKIP LOCKED` | libera `PUBLISHING` huérfano > 2 min y recalcula `nextAttemptAt` | `FAILED` > 0 |
| `audit-chain-verify` | diario | por tenant | cursor | recalcula y compara la cadena de hash | cadena rota ⇒ alerta crítica |
| `purge-idempotency` | diario | 5000 | igual | borra registros con `expires_at < now()` | — |
| `reconcile-crm` | semanal | 500 | cursor | sincroniza contactos y oportunidades sin PII | cualquier fallo |
| `expire-carts` | 15 min | 500 | cursor | `EXPIRED` + `CartExpired` (WF-22) | — |
| `reconcile-stock` | diaria | por nodo | cursor | `stock_item.on_hand` ↔ suma de `stock_movement`; diferencia → `ADJUST` auditado y `ReconciliationMismatch` (WF-21) | cualquier diferencia |
| `reconcile-credit` | diaria | por partner | cursor | cartera del ERP ↔ `credit_account`; diferencia → recalcular cupo y bloquear si corresponde (WF-27/WF-41) | cualquier diferencia |
| `reconcile-invoices-erp` | diaria | 1000 | cursor | `invoice` ↔ ERP (total, estado, `issued_at`); diferencia → caso de Finanzas, nunca editar la factura (WF-41) | cualquier diferencia |

Todo job es paginado, con cursor y con avance registrado; ninguno hace `SELECT` de la tabla completa. Los jobs corren con un contexto de tenant explícito y dejan `AuditEvent` cuando cambian estado de negocio.

---

## 6. Compensaciones: sagas locales y reconciliación

### 6.1 Principio

No hay transacciones distribuidas ni 2PC. Cada paso externo tiene una **compensación explícita** que es un comando idempotente del dominio; los pasos internos van en la misma transacción local; los pasos externos se ejecutan por outbox. Si una compensación no puede ser automática, el sistema queda en un estado terminal conocido con alerta y runbook, nunca en un estado intermedio ambiguo.

### 6.2 Matriz de compensaciones

| Escenario | Lo que ya ocurrió | Compensación | Estado final | Alerta / intervención |
|---|---|---|---|---|
| Reserva falla al confirmar la orden | Orden creada, sin reserva | Reintentar otro nodo; si no hay ATP → `ON_HOLD` o `BACKORDER` | `ON_HOLD` / `BACKORDER` | Ninguna si hay salida; sí si la orden queda sin salida |
| Reserva expira entre `confirm` y `allocate` | Orden `CONFIRMED` | Re-reservar; si no hay ATP, `ON_HOLD` con motivo | `ON_HOLD` | Sí: `RESERVATION_EXPIRED` en orden confirmada |
| Cancelación después de facturar | Orden facturada | Nota crédito; liberar reserva solo si no se despachó | `CANCELLED` / `RETURNED` | Sí: revisar crédito y ERP |
| Cancelación después de despachar | Envío en curso o entregado | No se cancela: RMA | `RETURNED` | Flujo normal de RMA |
| Aprovisionamiento falla tras 5 intentos | Suscripción en `PROVISIONING` | No facturar (no se factura hasta `ACTIVE`); reintentar o cancelar; si una suscripción ya activada se cancela o se re-aprovisiona y falla, nota crédito por el importe no consumido | `PROVISIONING_FAILED` | **Sí**, siempre: Operaciones decide |
| Entitlement revocado o reducido por el fabricante | Suscripción `ACTIVE` | Suspender con motivo `ENTITLEMENT_REVOKED`; ajustar asientos si el partner acepta | `SUSPENDED` | Sí: caso de reconciliación |
| Pago rechazado en renovación | `Renewal` en `PENDING_PAYMENT` | Reintento; si vence el plazo, `LAPSED`; la suscripción sigue hasta `endDate` | `FAILED` → `LAPSED` | Sí: aviso a CRM y al partner |
| Envío perdido o dañado | `Shipment` en tránsito | Reenvío o RMA; nota crédito si no se repone | `RETURNED` | Sí: reclamo a transportadora |
| Aprobación de descuento tras vencer la cotización | Aprobación registrada | Nada: la versión ya no puede convertirse; se crea versión nueva | `EXPIRED` | No |
| Doble aprovisionamiento por respuesta perdida | Entitlement emitido dos veces | Idempotencia del fabricante + reconciliación por asientos; cancelar el duplicado | `ACTIVE` con un solo entitlement | Sí: discrepancia de reconciliación |

### 6.3 Reconciliación programada

| Reconciliación | Frecuencia | Fuente A | Fuente B | Discrepancia → acción |
|---|---|---|---|---|
| Órdenes ↔ ERP | horaria | `sales_order` `CONFIRMED` sin `externalRef` > 30 min | ERP | Reencolar el evento o alertar como `FAILED` |
| Facturas ↔ ERP | diaria | `invoice` (`total`, `status`, `issuedAt`) | ERP | Caso para Finanzas; prohibido editar la factura: nota crédito |
| Cartera ↔ crédito | diaria | ERP (cupo, cartera) | `creditStatus` local | Recalcular cupo y bloquear si corresponde |
| Suscripciones ↔ fabricante | diaria | `subscription.quantity`, `status`, `endDate` | entitlement del fabricante | `ReconciliationMismatch`; suspender si falta entitlement |
| Stock ↔ movimientos | diaria | `stock_item.on_hand` | suma de `stock_movement` | `ADJUST` con auditoría y motivo |
| Reservas vencidas | cada hora | `stock_reservation` `HELD` vencidas | job de expiración | Re-ejecutar barrido y alertar |
| Cadena de auditoría | diaria | `audit_event` recalculado | `hash` almacenado | Alerta crítica de seguridad |

Toda discrepancia publica `ReconciliationMismatch` con `{type, entityRef, expected, actual}`; queda en auditoría, genera alerta y, si requiere trabajo humano, se registra su resolución con actor y motivo. Una discrepancia abierta más de 24 h es un incidente operativo. Cada fila tiene paquete y job: órdenes↔ERP y facturas↔ERP en WF-41; cartera↔crédito en WF-27/41; suscripciones↔fabricante en WF-35; stock↔movimientos y reservas vencidas en WF-21; cadena de auditoría en WF-14; CRM en WF-42.

### 6.4 Evidencia y trazabilidad de la compensación

Cada compensación deja: el evento que la originó (`correlationId`), el comando que la ejecutó, el `AuditEvent` con el antes/después y el estado final. La consola de operaciones muestra las compensaciones por `correlationId`, no solo por tabla.

---

## 7. Aislamiento multi-tenant, seguridad y auditoría

### 7.1 Multi-tenancy

- `tenant_id` **nunca** viene del cuerpo de la petición ni del path: se deriva del token (`tid`) y se propaga en un `TenantContext` que fija el repositorio.
- **Row Level Security en PostgreSQL** como garantía estructural: `ENABLE ROW LEVEL SECURITY` y `FORCE` en toda tabla comercial; política `tenant_isolation USING (tenant_id = current_setting('app.tenant_id')::uuid) WITH CHECK (tenant_id = current_setting('app.tenant_id')::uuid)`; la conexión ejecuta `SET LOCAL app.tenant_id` al abrir la transacción. Las tablas hijas que en V1 no tenían `tenant_id` (`sku`, `price_list_item`) lo reciben desnormalizado y backfilleado en `V3` (WF-04) con FK compuesta a su padre; `stock_item` nace con `tenant_id` en `V12` (WF-19). Ninguna tabla comercial queda sin política por ser «hija». **Excepción declarada:** `tenant`, `manufacturer`, `manufacturer_program`, `certification`, `currency_config`, `fx_rate` y `tax_rate` son referencia global de plataforma; tienen RLS de solo lectura para tenants (`USING (true)`) y escritura reservada al rol de plataforma. La lista completa y la convención están en `02` §6.
- Defensa en profundidad: filtro en el repositorio + validación de pertenencia en el servicio de aplicación + RLS. El rol de la aplicación no tiene `BYPASSRLS`; solo las migraciones y los jobs administrativos usan un rol separado, auditado.
- Claves compuestas `(tenant_id, id)` en las relaciones internas; las referencias cruzadas entre contextos incluyen `tenant_id`.
- **FK entre contextos:** solo se permite `FOREIGN KEY` hacia agregados de referencia estables (`tenant`, `partner`, `manufacturer`); hacia agregados transaccionales mutables (`quote`, `order`, `invoice`, `stock_item`, `subscription`) se referencia por ID con validación en aplicación y reconciliación. Esto explica la FK `sales_order → partner` de V14.
- Acceso cross-tenant: solo por rol `platform-admin` con `AccessPolicy` explícita y auditoría; los reportes agregados se publican anonimizados.
- **Prueba `TenantIsolationTest`**: parametrizada por endpoint; para cada recurso, el tenant B pide un id del tenant A y debe recibir `404` (no 403, para no revelar existencia), sin efectos; el `AuditEvent` del intento lo emite `@Audited` (WF-14). Implementado en WF-13: `TenantEndpointIsolationTest` recorre 8 endpoints con id (orden leer/confirmar/cancelar, usuarios rol/revocar, credenciales rotar/revocar, replay de outbox) y verifica `404` y estado intacto; destapó que `ordering` y el replay del outbox dependían solo de la RLS y ahora filtran además por el tenant del contexto (defensa en profundidad).

### 7.2 Autenticación y autorización

- OIDC con el IdP corporativo; JWT de acceso con vida ≤ 15 min, claims `sub`, `tid`, `roles`, `scope` y `tv`; refresh con rotación; revocación mediante `token_version` en `user_account`. El filtro de tenant (WF-12) verifica en cada petición que exista una cuenta `ACTIVE` con `idp_subject = sub` en el tenant `tid` y que `tv` coincida con `user_account.token_version`; si no, `401 UNAUTHENTICATED`. Los roles y permisos efectivos de `/me` se resuelven en la base del tenant (no en el claim), de modo que un token con roles añadidos no eleva privilegios. El `sub` es el sujeto del IdP: el mismo `sub` en dos tenants son dos cuentas distintas.
- Clientes de API: *client credentials*, secreto guardado como Argon2id o bcrypt, dos claves activas en rotación, scopes mínimos, límite de tasa y bloqueo por intentos fallidos.
- Autorización RBAC + ABAC en el servicio de aplicación (no en el controlador): `AccessPolicy` evalúa rol, recurso, acción y condición (`territorio`, `segmento`, `fabricante autorizado`, vigencia de certificación). Por defecto: denegar.
- **Implementado en WF-13:** `access_policy` (WF-13) guarda las reglas del tenant (`subject` `*`/`role:`/`user:`/`sub:`, `resource`, `action`, `condition_json`, `effect`, `priority`, vigencia, RLS) y se suman a la **matriz base** del `PermissionCatalog` (22 permisos `recurso:accion`; 7 roles: `PLATFORM_ADMIN`, `ADMIN`, `SALES_MANAGER`, `SALES`, `FINANCE`, `RESELLER`, `VIEWER`). `PolicyEvaluator`: sin roles → `NO_ROLES` (`403 FORBIDDEN`); `DENY` explícito gana; una `ALLOW` aplicable permite (gana la de mayor prioridad); si nada aplica → `NO_POLICY` (`403 NOT_AUTHORIZED`). Condiciones: `roleIn`, `in`, `attrEquals` (`actor.partnerId == resource.partnerId`), `tenantMatch`, `crossTenant` (solo `PLATFORM_ADMIN` y con política explícita, auditada como `CrossTenantAccess`) y `all`/`any`. `@RequiresPolicy` lo intercepta `AuthorizationAspect` en orden 200 (después de `@PreAuthorize`, que responde `403 FORBIDDEN`); los roles efectivos se leen de `user_role` en la base del tenant, no del claim. Cada denegación escribe `AuthorizationDenied` en `audit_event` (`resource`, `action`, `reason`, `policyId`, `roles`, `correlationId`) en transacción propia `REQUIRES_NEW`; el alta de política escribe `AccessPolicyDefined`. `ActorAttributesResolver` provee los atributos del sujeto (`actor.partnerId` lo implementa WF-07 contra `partner`).
- Separación de funciones: aprobador distinto de quien solicita; las acciones de alto riesgo (cancelar factura, liberar cupo manualmente, re-ejecutar DLQ) exigen rol + justificación escrita en la auditoría.
- Límite de tasa por tokens por tenant y endpoint; `429` con `Retry-After`. **Implementado en WF-13:** `RateLimitFilter` (orden −50, tras la cadena de seguridad y antes de la idempotencia) con cubo de fichas en memoria por `tenant|sujeto|método ruta` (`nexsys.rate-limit.capacity/refill-per-second`, por defecto 120 y 20/s); al agotarse responde `429 TOO_MANY_REQUESTS` con `Retry-After` en segundos y el mismo `ProblemDetail`. Es local al proceso: el límite distribuido (Redis) queda para E14.

### 7.3 Auditoría íntegra

- `audit_event` es **append-only**: el rol de la aplicación solo tiene `INSERT`/`SELECT`; un trigger rechaza `UPDATE` y `DELETE`.
- Integridad por cadena de hash por tenant: `hash = SHA-256(prev_hash ‖ tenant_id ‖ occurred_at ‖ actor_id ‖ action ‖ resource_type ‖ resource_id ‖ before_hash ‖ after_hash ‖ correlation_id)`; `prev_hash` es el hash del evento anterior del tenant. El verificador diario recalcula la cadena y compara.
- Exportación periódica a almacenamiento WORM o SIEM; `before`/`after` redactan datos sensibles (documento, correo, teléfono) manteniendo la huella `before_hash`/`after_hash`.
- **Límite de truncamiento:** el verificador recalcula la cadena y compara con `audit_chain_head.last_hash`; si un atacante con el rol de aplicación borrara los últimos eventos y rebobinara la cabeza, la verificación local no lo detectaría. Por eso la cabeza se escribe con un trigger que solo permite avanzar (`last_sequence` monótona) y la exportación WORM/SIEM es la prueba externa de no truncamiento.
- Cada acción sensible (`DiscountApproved`, cambio de cupo, cancelación, replay, cambio de configuración) es un `AuditEvent` con actor y `correlationId`.
- **Implementado en WF-14:** `AuditHash` aplica la fórmula con codificación canónica `v1|prev|tenant|occurred_at|actor|action|resource_type|resource_id|before_hash|after_hash|correlation_id` (campos unidos por `|`, nulos como vacío, `occurred_at` truncado a microsegundos e ISO-8601 UTC) y `before_hash`/`after_hash` son el SHA-256 del JSON sellado. `AuditChainService` (implementa `shared.audit.AuditRecorder`) escribe en `REQUIRES_NEW` con la cabeza `audit_chain_head` bloqueada con `SELECT … FOR UPDATE`, de modo que los eventos concurrentes del tenant se serializan sin huecos ni bifurcaciones (probado con 20 append en 8 hilos); si dos transacciones crean la cabeza a la vez, la que choca con la PK se reintenta una vez. `AuditChainVerifier` recalcula la cadena y la contrasta con la cabeza: `SEQUENCE_GAP`, `LINK_MISMATCH`, `HASH_MISMATCH`, `HEAD_MISMATCH`; se expone en `POST /api/v1/audit/verify` (ADMIN, `audit:verify`) y la consulta paginada (≤ 200) en `GET /api/v1/audit-events` (ADMIN, `audit:read`). El trigger `trg_audit_chain_head_monotonic` (V8_2) rechaza rebobinar `last_sequence`, cambiar de tenant o borrar la cabeza; un `UPDATE`/`DELETE` directo sobre `audit_event` sigue rechazado por el trigger append-only salvo que un rol con privilegios de DBA lo desactive (en ese caso la verificación detecta `HASH_MISMATCH`). `@Audited` + `AuditAspect` (`@AfterReturning`, solo si el método terminó bien) dejan evento en `IdentityService` (invite/assignRole/revokeAccess), `ApiCredentialService` (issue/rotate/revoke) y `OrderService` (confirm/cancel), con `before`/`after` sellados cuando el comando o el resultado implementan `shared.audit.AuditPayload`. Job diario `audit-chain-verify` (03:45, `nexsys.audit.verify-cron`) sobre `tenants_with_audit_events()`; la cadena rota se registra como `ERROR` en el log (alerta y dashboard son WF-49). La exportación WORM/SIEM y la redacción de datos sensibles en `before`/`after` quedan pendientes (WF-49/WF-51) y son el límite de truncamiento declarado.

### 7.4 Superficie de API y errores

- Errores RFC 9457 (`application/problem+json`) con `code` estable, `correlationId`, `tenantId` y campos de detalle (`errors[]`, `retryAfter`); la cabecera `X-Correlation-Id` viaja en toda respuesta (WF-02). El catálogo canónico —código, HTTP, paquete dueño y condición— está en `06` §11.3; el enum `ErrorCode` es la semilla y cada paquete agrega su constante con prueba, sin sinónimos.
- Límites: cuerpo ≤ 1 MB, página ≤ 200 elementos, timeout de petición 10 s; paginación con offset en listados de negocio y cursor opaco en listados append-only o de alto volumen (`02` §9). Validación en el borde (formato) y en el dominio (reglas); el total enviado por el cliente nunca se acepta: se recalcula.
- Contratos OpenAPI 3.1 versionados; un cambio incompatible rompe CI y exige nueva versión de endpoint.

### 7.5 Gobernanza de la IA

- La IA no tiene credenciales de escritura. Todas las tools de lectura se ejecutan con el token del usuario (tenant y rol derivados de él, no del prompt).
- Límites por turno: máximo 6 llamadas a tools, timeout de 2 s por tool, sin SQL libre ni ejecución de código. La salida de cada tool se valida contra un JSON Schema antes de pasarla al modelo.
- `draft_quote` es la única tool que prepara una escritura, y **no persiste**: devuelve un `DraftQuote` en memoria (líneas, `priceCalculationId`, `validUntil`, avisos). La creación real del `Quote` en `DRAFT` ocurre por `POST /api/v1/quotes/drafts` con confirmación humana explícita (`X-Confirm-Draft`) y con el token del usuario; el copiloto no envía ni aprueba.
- Defensa frente a inyección de prompt: el contenido recuperado (RAG) se trata como datos, se delimita y nunca se interpreta como instrucción; las tools disponibles son una lista blanca por rol.
- Los datos de entrenamiento/evaluación son un golden set con casos reales; gates: exactitud de tool calls ≥ 98 %, precio/stock exactos = 100 %, groundedness ≥ 95 %, tasa de escalado a humano dentro del rango esperado.
- Trazas por `conversationId` con tools y fuentes, sin secretos ni PII innecesaria.
- **Aislamiento del RAG:** cada fragmento lleva `tenant_id` y `manufacturer_id` en metadatos; `search_knowledge` filtra por el tenant y las autorizaciones del usuario antes de recuperar y una prueba verifica que el tenant B no obtiene fragmentos del tenant A.

---

## 8. Datos, restricciones y migraciones

### 8.1 Reglas de esquema

- PostgreSQL; toda tabla comercial con `tenant_id` (también las hijas, desnormalizado), `created_at`, `created_by`, `updated_at`, `updated_by`; `version` en raíces de agregado; `id` UUID. Únicas excepciones: las tablas de referencia global listadas en `02` §6 (`tenant`, `manufacturer`, `manufacturer_program`, `certification`, `currency_config`, `fx_rate`, `tax_rate`), que no llevan `tenant_id`.
- Integridad referencial **dentro** del mismo contexto (`FOREIGN KEY`); entre contextos se referencia por ID con validación en aplicación y reconciliación, salvo la excepción declarada en §7.1 para agregados de referencia estables (`tenant`, `partner`, `manufacturer`). Todo FK compuesto incluye `tenant_id`.
- `CHECK` para cantidades (`>= 0`), dinero (`>= 0`), enums de estado y coherencia de fechas (`valid_to > valid_from`, `due_date >= issued_date`).
- Índices únicos parciales de §3.2 y los índices de operación: `outbox_event (status, next_attempt_at, created_at)`, `inbox_message (consumer, message_id)` único, `stock_reservation (status, expires_at)`, `audit_event (tenant_id, occurred_at)`, `availability_promise (sku_id, node_id, observed_at desc)`, búsqueda de catálogo con GIN/trigram y pgvector para RAG.
- Los datos de referencia (monedas, tasas de impuesto, políticas, tasas de cambio) se versionan con vigencia y no se editan: se agrega versión nueva.

### 8.2 Migraciones expand/contract

1. **Expand**: agregar columnas/tablas nullable o con valor por defecto; nunca romper el contrato que usa la versión anterior de la aplicación.
2. **Backfill**: proceso paginado y reanudable; si toca muchas filas, en lotes con `WHERE` por clave y con verificación de conteo.
3. **Contract**: cambiar escrituras a la nueva forma, desplegar, y solo en una versión posterior eliminar lo viejo.

Flyway con validación de checksum; prueba de migración limpia en base vacía; prueba de despliegue con la versión anterior conviviendo. No se renombra una columna: se agrega, se migra, se deja de usar y se elimina.

### 8.3 Eventos y retención

- Los eventos publicados son inmutables y versionados (`eventVersion`); un cambio de significado es un tipo nuevo. El consumidor aplica upcasters por versión.
- `outbox_event` retiene los publicados 30 días (configurable); los `FAILED` no se purgan hasta resolverse. `audit_event` se retiene según política legal y se exporta; nunca se purga sin exportación verificada.

---

## 9. Operación: SLO, alertas y recuperación

### 9.1 SLI y SLO

| SLI | Definición | SLO | Presupuesto de error / alerta |
|---|---|---|---|
| Disponibilidad de lectura de catálogo | peticiones no-5xx / totales | 99,9 % mensual | 43 min/mes; alerta al 50 % consumido |
| Latencia de `POST /api/v1/pricing/calculations` | p95 | < 500 ms | alerta si p95 > 500 ms por 10 min |
| Latencia de confirmación de orden | p95 | < 2 s | alerta si p95 > 2 s por 10 min |
| Éxito de confirmación de orden | 2xx/3xx / no-4xx | ≥ 99,5 % | alerta si < 99,5 % en 15 min |
| Lag del outbox | edad del evento `PENDING` más antiguo | p95 < 5 s; máximo 60 s | page si > 60 s |
| Profundidad de DLQ | mensajes | 0 en régimen | page si > 0 durante 5 min |
| Barrido de reservas | retraso del job | < 2 min | alerta si > 5 min |
| Discrepancias de reconciliación | abiertas | 0 abiertas > 24 h | incidente operativo |
| Pérdida de orden confirmada | órdenes sin evento | 0 (duro) | page inmediata |
| Sobreventa | reservas > ATP | 0 (duro) | page inmediata |

### 9.2 Alertas y runbooks

| Alerta | Umbral | Primer paso del runbook |
|---|---|---|
| `OutboxBacklog` | > 500 pendientes o el más antiguo > 5 min | Revisar relay vivo, bloqueos de BD, Kafka; escalar réplicas; revisar `lastError` |
| `OutboxFailed` | cualquier evento `FAILED` | Inspeccionar payload y error; corregir causa; replay con el mismo `eventId` |
| `DlqNotEmpty` | > 0 durante 5 min | Ver `inbox_message.error`; corregir; replay idempotente; confirmar dedupe |
| `CircuitOpen` | breaker abierto | Identificar endpoint; verificar dependencia; operar por outbox mientras vuelve |
| `ReservationSweepLag` | > 5 min | Revisar job y bloqueos; ejecutar barrido manual paginado |
| `ProvisioningFailed` | cualquier suscripción en ese estado | Ver intentos y error del fabricante; reintentar o cancelar con reverso |
| `ReconciliationMismatch` | cualquiera | Abrir el caso, comparar fuentes, resolver y registrar motivo |
| `AuditChainBroken` | verificación fallida | Incidente de seguridad: aislar, revisar desde el último hash válido, restaurar evidencia |
| `TenantIsolationAlert` | 404/403 cruzado repetido | Revisar token y consulta; bloquear cliente si es intento sistemático |

### 9.3 Recuperación y operación

- **Respaldo**: PITR con WAL continua; RPO ≤ 5 min; RTO ≤ 2 h; simulacro de restauración mensual con evidencia (fecha, tiempo, verificaciones).
- **Degradación**: si Kafka cae, el outbox retiene y la operación local sigue; si el ERP cae, los eventos esperan en outbox; si el fabricante cae, el aprovisionamiento queda en cola con estado visible; si la réplica de lectura cae, se lee del primario.
- **Despliegue**: rolling o blue/green; migraciones expand/contract; *feature flags* por módulo; canary con una orden sintética en tenant sandbox cada minuto (crear → confirmar → consultar → cancelar con nota crédito).
- **Incidentes**: severidad 1 si hay pérdida, duplicación, sobreventa o fuga entre tenants; se congela el despliegue, se aísla el agregado, se concilia por eventos y auditoría, y el postmortem produce una prueba que reproduce el fallo.

---

## 10. Cómo se prueba: gates de CI

| Nivel | Qué cubre | Herramienta | Gate |
|---|---|---|---|
| Unitario y propiedades | Invariantes, `Money`, prorrateo, precedencia, máquinas de estado | JUnit 5 + jqwik | 100 % verde; mutación del dominio ≥ 70 % |
| Arquitectura | Capas de `PKG-01`, dependencias de `PKG-02`, dominio sin Spring MVC, Jackson ni servicios de aplicación (JPA permitido en el agregado, decisión 24-dic) | ArchUnit | Cualquier violación rompe el build |
| Integración | PostgreSQL real: outbox, idempotencia, RLS, `SKIP LOCKED`, reintentos | Testcontainers + JUnit | 100 % verde; H2 no se usa para estas pruebas |
| Contrato | OpenAPI, stubs de ERP/CRM/fabricante | Diff de esquema + WireMock/Pact | Cambio incompatible rompe el build |
| Inyección de fallos | Relay caído tras publicar, timeout a mitad de transacción, 500 del fabricante, entrega doble | Pruebas de integración con fallos programados | 100 % verde |
| Carga | Camino cotizar → ordenar → confirmar | k6 | p95 dentro de SLO; soak de 1 h sin fuga |
| Seguridad | OWASP baseline, dependencias, imagen, secretos | ZAP, escaneo SCA/DAST | Sin hallazgos altos abiertos; pentest antes de GA |
| IA | Golden set de ≥ 60 casos | Arnés de evaluación | Umbrales de §7.5 |

### 10.1 Pruebas obligatorias por contrato

1. Dos hilos reservan el último ATP → exactamente uno gana; el otro recibe `INSUFFICIENT_ATP` o entra en backorder.
2. Dos `POST /orders` con la misma `Idempotency-Key` y el mismo cuerpo → una sola orden, dos respuestas idénticas; con distinto cuerpo → `422`.
3. Relay muere entre publicar y marcar → el consumidor recibe el evento dos veces → un solo efecto (inbox).
4. `confirmOrder` con fallo de escritura de outbox → rollback completo: no hay orden ni evento.
5. Transición ilegal (`SENT → CONVERTED`) → `409` y estado sin cambio.
6. Tenant B pide la orden del tenant A → `404`, sin efectos, con auditoría del intento.
7. Dos aprobaciones concurrentes de la misma versión → una `200`, una `409`; aprobador = solicitante → `403`.
8. Tres líneas con fracciones de centavo → `sum(line.total) = invoice.total` y `roundingAdjustment` visible.
9. Prorrateo de 12 días sobre 365 + alta y baja el mismo día → delta 0.
10. Fabricante no responde 5 veces → `ProvisioningFailed`, suscripción en `PROVISIONING_FAILED`, sin `InvoiceIssued`.
11. Dos órdenes concurrentes por el último cupo de crédito → una confirma y la otra recibe `409 CREDIT_LIMIT_EXCEEDED`; el libro de cupo queda cuadrado (P-17).
12. Suscripción `ACTIVE` → factura inicial; alta de 10 asientos el día 180 → factura prorrateada; baja de 5 asientos → nota crédito; renovación → factura de término completo; reintento con la misma `Idempotency-Key` no duplica el documento.
13. Dos relays concurrentes y un `FAILED` intermedio: los eventos del mismo `aggregateId` se publican en orden y un fallo bloquea a los posteriores hasta replay.

---

## 11. Cambios al modelo que introduce este documento

| Cambio | Dónde queda | Por qué |
|---|---|---|
| `PROVISIONING_FAILED` como estado de `Subscription` (reintento → PROVISIONING; cancelación → CANCELLED) | doc 02 §4.10 y §7 · `SM-03` | Un fallo permanente de aprovisionamiento no puede quedar en un limbo |
| Evento `ProvisioningFailed` | doc 02 §8 | Dispara alerta, compensación y decisión humana |
| Evento `ReconciliationMismatch` | doc 02 §8 | Evidencia uniforme de toda discrepancia |
| `OutboxEvent` += `nextAttemptAt`, `lastError`, `lockedUntil`, `eventVersion` | doc 02 §4.12 | Reclamo seguro y reintentos observables |
| `Invoice` += `fxRate`, `fxRateDate`, `fxSource`, `roundingTotal`; `InvoiceLine` += `roundingAdjustment` | doc 02 §4.9 | Exactitud y auditoría de moneda y redondeo |
| `PriceCalculation` += `inputsHash` | doc 02 §4.5 | Determinismo verificable (P-06) |
| Restricciones `CHECK` de stock y unicidad de reserva/serial | doc 05 §2.3, §3.2 | La base impide la sobreventa aunque falle la aplicación |
| Aprobación de descuento: dueño único `DiscountRequest`; `quote_approval` como historial | doc 02 §4.5 y §4.7 · `06` WF-17, WF-24 | Evita dos agregados decidiendo lo mismo |
| `draft_quote` sin persistencia; creación solo con confirmación (`X-Confirm-Draft`) | doc 03 §7.2 · `06` WF-44, WF-46 | La IA no escribe el dominio (P-13) |
| `tenant_id` desnormalizado en `sku`, `price_list_item` (V3) y `stock_item` (V12) | `06` WF-04, WF-19 | RLS aplicable a tablas hijas |
| Catálogo de errores abierto con `PRECONDITION_FAILED`; `FX_RATE_UNAVAILABLE` como nombre único | `06` WF-02, WF-18 | Un código por condición, sin sinónimos |
| Aprobación de descuento: Sales dueño de `QuoteApproval`/`QuoteVersion`; pricing llama a `QuoteApprovalPort`; aprobar crea versión N+1 y marca N `SUPERSEDED` | `02` §4.7 · `06` WF-17, WF-24 | Un solo escritor por agregado |
| Sobre de eventos con `correlationId`, `causationId`, `aggregateVersion`; reclamo del relay en orden por agregado; `FAILED` bloquea posteriores | `02` §4.12 · `06` WF-03, WF-30 | Trazabilidad causal y orden real |
| `reserved` = reservas `HELD`, `allocated` = reservas `CONFIRMED`; confirmar mueve `reserved → allocated`; despachar resta `allocated` y `onHand`; backorder `BACKORDER → ALLOCATED` | `02` §4.6 · `05` §2.3 · `06` WF-20, WF-21, WF-28 | Contadores de stock completos |
| Libro de cupo `credit_account` (`reserved_amount`, `consumed_amount`) y `P-17` | `02` §4.8 · `05` §2.6 · `06` WF-27 | No sobreasignar crédito |
| `Invoice` con origen único (`ORDER`, `SUBSCRIPTION`, `SEAT_CHANGE`, `RENEWAL`); Billing consume `SubscriptionActivated`, `SeatChanged`, `RenewalCompleted` | `02` §4.9/§4.10 · `06` WF-31, WF-32, WF-34, WF-35, WF-36 | Facturación recurrente completa |
| `SalesOrder` con `fxRate`/`fxRateDate`/`fxSource`; `taxRate` en líneas; `PriceCalculation` sin impuestos; `QuoteVersion.validUntil` incluye vigencia de `tax_rate` | `02` §4.5/§4.7/§4.8 · `05` §4.4/§4.5 · `06` WF-15, WF-23, WF-26 | Congelamiento verificable |
| Convención de esquema: tenant vs referencia global; `tenant_id` en hijas; FK cross-context solo a referencia estable | `02` §6 · `05` §7.1/§8.1 · `06` §3.3 | RLS y FK sin ambigüedad |
| Matriz de idempotencia por comando; `seat_change_id` único; `createTenant` por clave natural | `05` §3.1/§3.2 · `06` WF-31, WF-33, WF-34, WF-36 | Cobertura real de P-02 |
| Orden de ejecución: WF-29 en E7 antes de WF-25/WF-26 (E8) | `06` §4, §6.3, §9 | El filtro existe antes de quien lo exige |

---

## 12. Límites honestos: qué promete «100 %» y qué no

Dentro de sus supuestos, este diseño convierte cada garantía en un mecanismo y cada mecanismo en una prueba. Eso es lo máximo que un diseño puede prometer antes de ejecutarse. Fuera de eso, quedan estos límites, y conviene decirlos antes de que alguien los pregunte:

- **Supuestos de infraestructura**: PostgreSQL con HA y PITR, Kafka con replicación, IdP disponible, KMS para secretos. Si el proveedor no ofrece HA/PITR, las garantías P-15 cambian de número y hay que renegociarlas.
- **Supuestos del negocio a confirmar**: si el crédito se decide en el ERP o en el marketplace, si la factura fiscal la emite un proveedor certificado distinto, si Progress/OpenEdge sigue siendo el sistema de registro de una parte. Cada respuesta ajusta un adaptador y su contrato, no la arquitectura.
- **Lo que la robustez no cubre**: la corrección de las reglas comerciales que acuerde el negocio (el software no puede hacer «correcto» un precio mal pactado); la calidad de los datos maestros del fabricante; el fraude cometido con credenciales legítimas; el rendimiento real bajo una carga que aún no se ha medido.
- **Deuda intencional**: este documento cierra contratos; la implementación parte del vertical slice y de los gates de §10. Mientras no existan las pruebas de §10.1, las propiedades son **especificadas**, no **verificadas**. El documento lo dice en cada fila; no se debe presentar de otra forma.

---

## 13. Cómo defenderlo en sesenta segundos

> «El diseño no es robusto porque use outbox o bloqueo optimista: es robusto porque cada garantía tiene un mecanismo y una prueba que falla si se rompe. Por ejemplo: una reserva no se calcula y se guarda, es un `UPDATE` condicional con un `CHECK` y un índice único parcial, y hay una prueba de dos hilos sobre el último ATP. Una orden se escribe con su evento de outbox en la misma transacción, un `Idempotency-Key` y restricciones únicas por cotización, y hay una prueba de doble `POST` que devuelve la misma orden. El dinero se redondea solo en las fronteras, con `HALF_UP`, y el residuo se asigna y se registra. Un fallo del fabricante no deja la suscripción en el aire: agota reintentos, queda en `PROVISIONING_FAILED` y no se factura. Y el aislamiento entre tenants no depende de que el programador recuerde poner un `WHERE`: está en RLS y se prueba por endpoint.»
