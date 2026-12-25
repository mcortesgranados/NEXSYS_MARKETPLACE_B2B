# Módulo 3 — Integraciones ERP, CRM, fabricantes y Progress

## Cómo conectar el marketplace con lo que ya existe sin acoplarse ni duplicar la verdad

> **Alcance.** Este documento desarrolla la parte de integración que ya está diseñada en `03_analisis_y_arquitectura.md` §5 y en los paquetes WF-40…WF-43 de `06_plan_implementacion_detallado.md` §7.4. El código de integración de negocio (`erp-integration/`) todavía no existe; lo que sí existe en `marketplace-core` es el outbox transaccional, el relay, el sweeper, el replay y el inbox (WF-03, WF-30 en código; la prueba de integración PostgreSQL de WF-30 está pendiente).

> **Sobre Progress.** No hay confirmación pública de que Nexsys use OpenEdge u otro producto Progress. `03` §2.5 lo trata como **hipótesis a validar**. Este documento explica cómo se integraría en cada escenario posible, sin asumir cuál es el real.

---

## 1. Principio: integrar, no reemplazar

El marketplace no es el libro mayor. Cada sistema conserva su verdad (`01` §8):

| Sistema | Verdad que posee | Relación con el marketplace |
|---|---|---|
| ERP / facturación | Contabilidad, órdenes de venta, inventario contable, facturas, cartera | Dueño de la factura fiscal; el marketplace lleva `external_ref` y concilia |
| CRM | Cuentas, contactos, oportunidades, pipeline | Recibe eventos de red y renovación; no bloquea la operación |
| Fabricantes | Catálogo, precios de compra, stock, entitlement, aprovisionamiento | Se integra por API o portal; el marketplace guarda la última observación con su fecha |
| Logística | Tracking, seriales, prueba de entrega | Alimenta el estado de la orden y el fulfillment |
| Marketplace | Partner, contrato comercial, precio de venta, cotización, orden, suscripción | Coordina; no sustituye la contabilidad |

La consecuencia es **consistencia eventual explícita**: una orden confirmada sigue siendo válida aunque el ERP esté caído; el outbox y la reconciliación garantizan que se propague cuando vuelva (P-01, P-09).

---

## 2. Mapa de integraciones

| Destino | Dirección | Mecanismo | Eventos o llamadas | Paquete |
|---|---|---|---|---|
| ERP | Salida | Outbox → conector (`ErpOrderPublisher`, `ErpInvoicePublisher`) | `OrderConfirmed`, `InvoiceIssued` | WF-41 |
| ERP | Entrada | Webhook o encuesta → `ErpPaymentConsumer`, `ErpStockConsumer` | `PaymentReceived`, `StockSnapshotReceived` | WF-41 |
| ERP | Conciliación | Jobs programados | `reconcile-orders-erp` (horario), `reconcile-invoices-erp` y `reconcile-credit` (diarios) | WF-41, WF-27 |
| CRM | Salida | Conectores (`CrmAccountPublisher`, `CrmRenewalPublisher`) | `PartnerRegistered`, `ContractActivated`, `RenewalDue`, `RenewalQuoted` | WF-42 |
| CRM | Entrada | Consumidor (`CrmActivityConsumer`) | `QuoteSent` → actividad | WF-42 |
| Fabricantes | Salida | Adaptadores (`ManufacturerAdapter`) | catálogo, precios, stock, `provision`, `entitlement` | WF-43 |
| Fabricantes | Entrada | Ingesta por lotes idempotente y conciliación | `StockSnapshotReceived`, `ReconciliationMismatch` | WF-43 |
| Logística | Ambos | Adaptador de tracking y webhooks | `ShipmentDispatched`, `ShipmentDelivered` | WF-38, WF-39 |
| Mensajería | Interno | Kafka para integración hacia fuera y entre adaptadores | catálogo de `02` §8 | WF-30, WF-40 |

---

## 3. Contrato de eventos

El sobre es el de `03` §5.3 y `05` §3.3: `eventId` (UUID), `type`, `version`, `occurredAt` (ISO-8601 con zona), `tenantId`, `correlationId`, `causationId`, `payload`. Los cambios compatibles solo agregan campos opcionales; un cambio de significado exige una versión nueva del tipo.

Reglas que no se negocian:

1. **Outbox en la misma transacción.** Si la transacción hace rollback, no queda evento; si confirma, el evento existe aunque el broker esté caído.
2. **Entrega al menos una vez, efecto una sola vez.** El consumidor deduplica por `eventId` en `inbox_message`; el remitente mantiene la misma clave de idempotencia en los reintentos.
3. **Orden por agregado.** La partición es `tenantId:aggregateId`; el relay no publica un evento si hay otro anterior del mismo agregado pendiente; el consumidor descarta eventos obsoletos comparando `aggregateVersion`.
4. **DLQ con evidencia.** Tras agotar los reintentos, el mensaje va a DLQ con payload, error y traza; el replay manual usa el mismo `messageId` y es idempotente.
5. **Contratos versionados.** Los esquemas viven en `docs/events/*.v1.json`; `OutboxWriter` valida el esquema al escribir y un `EventUpcaster` traduce versiones antiguas. Un evento v2 contra un handler v1 va a DLQ, no se ignora.

Nunca se promete «exactly-once»: se garantiza *at-least-once* con consumidor idempotente (`03` §5.4, `05` §12).

---

## 4. Integración con el ERP

### 4.1 Qué viaja y qué no

| Flujo | Dirección | Qué lleva | Regla de oro |
|---|---|---|---|
| Orden confirmada | Marketplace → ERP | `orderId`, partner, líneas, totales en moneda de la orden, `external_ref` si existe | La orden local queda `CONFIRMED` aunque el ERP no responda; se reintenta con la misma clave |
| Factura emitida | Marketplace → ERP | `invoiceId`, `invoiceNumber`, líneas, impuestos, total, `external_ref` | La factura fiscal la emite el ERP; el marketplace no se convierte en libro mayor |
| Pago recibido | ERP → Marketplace | `paymentReference`, monto, moneda, factura | Se aplica por `UNIQUE (tenant_id, payment_reference)`; `PaymentReceived` lo produce Integration |
| Stock observado | ERP → Marketplace | SKU, nodo, cantidad, `observedAt` | Toda disponibilidad lleva `source` y `observedAt`; una diferencia sobre el umbral emite `ReconciliationMismatch` |

### 4.2 Reintentos, circuit breaker y conciliación

- Timeouts: conexión 2 s, lectura 5 s; dos reintentos idempotentes con la misma clave; circuit breaker (Resilience4j); solo se reintentan verbos idempotentes (WF-40).
- `ErpStubServer` (WireMock) simula 200, 500, timeout y 409 duplicado para las pruebas y la demo.
- Jobs de reconciliación:
  - `reconcile-orders-erp` (horario, 500 por lote): órdenes `CONFIRMED` sin `external_ref` después de 30 min → alerta y reintento.
  - `reconcile-invoices-erp` (diario): facturas contra ERP (total, estado, `issued_at`); la discrepancia abre un caso de Finanzas y **nunca** edita la factura.
  - `reconcile-credit` (diario): cartera del ERP contra `credit_account`; la discrepancia recalcula el cupo y bloquea si corresponde.

---

## 5. Integración con CRM

- **Salida:** `PartnerRegistered` y `ContractActivated` crean o actualizan la cuenta; `RenewalDue` y `RenewalQuoted` crean actividades para el ejecutivo comercial.
- **Entrada:** `QuoteSent` deja una actividad en la cuenta.
- **PII:** el payload solo lleva identificadores y campos permitidos; sin email, teléfono ni nombre de contacto. Hay una prueba explícita de PII en WF-42.
- **Aislamiento:** el mapeo tenant → cuenta CRM es explícito; un tenant no puede escribir en la cuenta de otro.
- **Caída del CRM:** no bloquea la renovación ni la operación; el evento va a DLQ y se replaya cuando vuelve. `reconcile-crm` semanal detecta cuentas faltantes.

---

## 6. Integración con fabricantes

- **Puerto común:** `ManufacturerAdapter` con `catalog`, `prices`, `stock`, `provision` y `entitlement`; `ManufacturerAdapterRegistry` resuelve el adaptador por fabricante. Un adaptador desconocido va a DLQ, no lanza una excepción no capturada.
- **Ingesta idempotente:** catálogo y precios por lotes con `source_batch_id`; el mismo lote dos veces no duplica SKU ni precios.
- **Disponibilidad:** `availability_promise` guarda `source` y `observed_at`; si el fabricante falla, se sirve el último snapshot con su antigüedad visible. Nunca un ATP sin fecha.
- **Aprovisionamiento:** `ProvisioningSaga` (WF-37) envía `ProvisioningRequested`, reintenta con backoff (1 s, 5 s, 30 s, 2 min, 10 min) y tras 5 intentos deja `PROVISIONING_FAILED` + `ProvisioningFailed`, sin facturar.
- **Entitlement:** `getEntitlement` alimenta la reconciliación diaria `reconcile-entitlements`; una diferencia emite `ReconciliationMismatch` con `subscriptionId`, `expectedSeats`, `observedSeats`, `source` y `observedAt`.
- **Pruebas:** `FakeManufacturerServer` para escenarios de éxito, error, revocación y latencia.

---

## 7. Progress/OpenEdge: hipótesis y patrones de integración

### 7.1 Lo que hay que confirmar antes de decidir

1. ¿Qué producto Progress se usa (OpenEdge/ABL, DataDirect, Sonic, MOVEit, otra cosa) y qué versión?
2. ¿Quién es el dueño funcional y técnico? ¿Hay equipo con acceso o es un proveedor externo?
3. ¿Existe API REST/SOAP, servicio de integración, cola o solo acceso a base de datos?
4. ¿Se permite lectura de réplica o CDC? ¿Hay restricciones de licenciamiento o de seguridad?
5. ¿Qué datos son maestros allí: partner, producto, precio, stock, orden, factura, cartera?
6. ¿Cuál es la latencia aceptable y la ventana de mantenimiento?

Estas preguntas son las de `00` §12 y `03` §11; la respuesta cambia el patrón, no el principio.

### 7.2 Patrones, de preferido a último recurso

| Patrón | Cuándo | Cómo | Riesgo y control |
|---|---|---|---|
| **A. API (REST/SOAP) del sistema** | Existe interfaz soportada | Conector con OAuth2/mTLS, timeouts, reintentos idempotentes, circuit breaker | Latencia y cuotas del proveedor; se controla con caché de lectura y reconciliación |
| **B. CDC / réplica de lectura** | Solo hay base de datos y se permite réplica | Publicación de cambios desde el motor o lectura de réplica hacia un topic; el marketplace solo lee | Nunca escribir en tablas del legado; el esquema se trata como contrato externo versionado |
| **C. Archivos por lotes (CSV/XML, SFTP)** | Sistemas antiguos sin API ni CDC | Entrega programada con checksum, `source_batch_id`, carga idempotente y acuse | Ventana de procesamiento y duplicados; se controla con hash y conciliación |
| **D. Acceso directo a base de datos** | Último recurso, solo lectura | Vista o réplica dedicada, usuario de solo lectura, sin escritura | Alto acoplamiento; se encapsula en un adaptador y se documenta como deuda con fecha de salida |

**Lo que no se hace:** escribir en las tablas del legado, compartir transacciones distribuidas (2PC) entre sistemas, ni asumir que el esquema del legado es el modelo del marketplace.

### 7.3 Capa anti-corrupción

- **Modelo canónico propio:** el marketplace no usa las tablas ni los nombres del legado; traduce en el adaptador.
- **Mapeo versionado:** `mapping_rule` (`endpoint_id`, `source_type`, `target_type`, `mapping_json`, `version`) permite cambiar el mapeo sin desplegar el dominio. Un cambio de mapeo se prueba contra el contrato y se documenta.
- **Idempotencia de entrada:** `source_batch_id` o clave natural por entidad; reprocesar un lote no duplica.
- **Reconciliación:** cada integración tiene su job y su evidencia (`ReconciliationMismatch`); una diferencia no se corrige a mano en la base.
- **Contrato de pruebas:** `ErpStubServer`, `FakeManufacturerServer` y fixtures de archivos permiten probar el conector sin el sistema real.

### 7.4 Si el legado solo permite archivos o base de datos

El plan de contingencia es el mismo en los dos casos: un **adaptador de entrada** que convierte el lote o la réplica en eventos del modelo canónico, con `source_batch_id`, validación de esquema, cuarentena para filas inválidas y conciliación diaria. El marketplace no se acopla al esquema del legado: si el legado cambia, cambia el adaptador.

---

## 8. Seguridad de las integraciones

| Control | Implementación |
|---|---|
| Autenticación | OAuth2 client credentials o mTLS; secretos en variables de entorno o vault, nunca en el repositorio |
| Autorización | Scopes mínimos por conector; el conector del ERP no puede leer datos de otro tenant |
| Datos | Solo los campos necesarios; PII minimizada; cifrado en tránsito |
| Auditoría | Cada mensaje con `correlationId`, `tenantId`, endpoint y resultado; `IntegrationSyncFailed` en fallos |
| Límites | Rate limit por endpoint; timeouts y circuit breaker; tamaño máximo de payload y de lote |
| Operación | Alertas por lag, `FAILED`, DLQ y discrepancias; runbooks de outbox atascado, DLQ creciente y restauración |

---

## 9. Observabilidad y operación

- **Métricas:** `outbox_lag_seconds`, `outbox_failed_total`, `dlq_size`, `reconciliation_open_total`, `integration_request_duration_seconds`, `provisioning_failed_total`.
- **Umbrales** (`05` §9.1): lag del outbox p95 < 5 s y máximo 60 s; DLQ 0 en régimen; discrepancias abiertas > 24 h es incidente; `PROVISIONING_FAILED` > 0 alerta.
- **Runbooks:** outbox atascado, DLQ creciendo, reserva huérfana, entitlement discrepante, restauración PITR, fuga entre tenants (WF-51).
- **Replay:** desde `POST /api/v1/integrations/outbox/{id}/replay` y `POST /integrations/dlq/{id}/replay`, auditado; el replay usa el mismo `eventId` y no duplica efecto (inbox).

---

## 10. Plan de entrega

| Paquete | Entrega | Sesiones | Etapa · gate |
|---|---|---|---|
| WF-40 | Marco de integración, contratos de eventos, DLQ, `OutboundClient` con circuit breaker, `DlqController` | 3 | E12 · G6 |
| WF-41 | Integración ERP: publicadores, consumidor de pagos y stock, stub, reconciliación de órdenes, facturas y cupo | 4 | E12 · G6 |
| WF-42 | Integración CRM: publicadores, consumidor de actividad, stub, minimización de PII, reconciliación semanal | 3 | E12 · G6 |
| WF-43 | Adaptadores de fabricante, ingesta idempotente, entitlement, reconciliación, `FakeManufacturerServer` | 4 | E12 · G6 |

**DoD de E12:** con el ERP simulado caído, la orden sigue válida y se propaga al volver; la DLQ es visible y el replay funciona; la reconciliación detecta una orden sin `external_ref` y un entitlement discrepante.

**Demo:** apagar `ErpStubServer`, confirmar una orden (queda `CONFIRMED`, el outbox reintenta), levantar el ERP y mostrar una sola entrega; forzar cinco fallos del fabricante y mostrar `PROVISIONING_FAILED`, DLQ y replay.

---

## 11. Riesgos y decisiones abiertas

| Riesgo | Señal | Mitigación |
|---|---|---|
| Progress sin API y sin réplica permitida | Solo acceso directo a base de datos | Patrón C/D encapsulado en adaptador; escalar a arquitectura y al dueño del legado |
| Doble fuente de verdad de crédito o facturación | Números distintos entre ERP y marketplace | ERP como fuente; libro local reconciliado; `ReconciliationMismatch` con dueño |
| Reintentos no idempotentes en el ERP | Órdenes o pagos duplicados | Claves de idempotencia, `external_ref`, inbox, pruebas con doble entrega |
| PII enviada al CRM o al proveedor del modelo | Auditoría de payload | Lista blanca de campos y prueba de PII |
| Reconciliación que nadie mira | Discrepancias abiertas > 24 h | Alerta a incidente; dueño semanal; runbook |

**Decisiones que hay que tomar antes de E12:** dueño del crédito (ERP o marketplace), volumen y frecuencia de órdenes, y si el ERP acepta lotes o solo tiempo real.

---

## 12. Cómo defenderlo en dos minutos

1. **El principio:** «Integro, no reemplazo. El ERP sigue siendo el libro mayor y el CRM el dueño del pipeline; el marketplace coordina y deja rastro.»
2. **El mecanismo:** «Outbox en la misma transacción, relay con `SKIP LOCKED`, entrega al menos una vez y consumidor idempotente por `eventId`; si el ERP está caído, la orden sigue válida y se propaga al volver.»
3. **La prueba:** «DLQ con evidencia y replay con el mismo `messageId`; reconciliación programada de órdenes, facturas, cupo y entitlements; cada discrepancia emite `ReconciliationMismatch` con evidencia.»
4. **Progress:** «No sé aún si Nexsys usa OpenEdge y con qué interfaz. Por eso no aposté a un mecanismo: si hay API, adaptador; si solo hay base de datos, réplica o CDC de solo lectura; si solo hay archivos, lote idempotente. En los tres casos el legado no se toca y el contrato vive en el adaptador.»
