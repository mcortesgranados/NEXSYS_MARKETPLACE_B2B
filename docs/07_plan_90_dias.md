# Módulo 7 — Plan de los primeros 90 días

## Diagnóstico, tramos verificables, métricas y gobierno para el rol de Senior Forward Deployed Engineer

> **Para qué sirve.** Es la respuesta a «¿qué harías en tus primeros 90 días?». No es una lista de tareas: es un plan con supuestos explícitos, hitos que se pueden verificar con un comando o un tablero, y un orden de sacrificio si la capacidad no alcanza. Se apoya en el horizonte ya dimensionado en `06_plan_implementacion_detallado.md` §10 y en las propiedades y SLO de `05_robustez.md`.

> **Regla de honestidad.** Los números de capacidad (15 sesiones por semana, 160 sesiones, 18 % de holgura) son un supuesto de planeación, no un compromiso de plazo. Todo lo que depende de sistemas de Nexsys (producto Progress, dueño del crédito, alcance real del marketplace) se marca como **hipótesis a confirmar en la primera semana**.

---

## 1. Punto de partida

Lo que se sabe por fuentes públicas (ver `00` §2 y `01`): Nexsys es un mayorista de valor agregado con una red de resellers, VARs, ISVs e integradores; ya opera un marketplace de canal (Nexsys CSP Store / Marketplace) con línea de crédito, facturación en USD, una factura por orden de compra, cargos proporcionales por asientos, renovaciones automáticas y compromisos trienales (3YC). El marketplace convive con ERP, CRM, portales de fabricantes y, posiblemente, un legado Progress/OpenEdge.

Lo que no se sabe y se asume para planear:

| Supuesto | Lo que cambia si es falso |
|---|---|
| El equipo tiene 1 persona dedicada en el rol (o el equivalente de 30 h efectivas/semana) | Con menos capacidad se aplica el orden de sacrificio de §9 |
| El ERP es el sistema de registro de facturación y cartera; el marketplace lleva un libro local de cupo reconciliado | Si el marketplace concede el crédito, cambia el adaptador de reconciliación (WF-27/WF-41) |
| Existe al menos una API o una réplica de lectura de los sistemas de registro | Si solo hay acceso a base de datos, se aplica el patrón D de `09` §8 |
| La entrevista y el arranque no obligan a reemplazar el marketplace actual | Si el mandato es reemplazar, el plan de migración es un trabajo aparte que hay que dimensionar antes del día 1 |

---

## 2. Tesis del plan

1. **Primero el camino que produce ingresos.** El orden es red comercial y precio → disponibilidad y reserva → cotización → orden → outbox → facturación → suscripción. Todo lo demás se construye encima.
2. **Cada tramo cierra con evidencia ejecutable.** Un gate es un comando o un tablero, no una opinión. Si no se puede demostrar, no está terminado.
3. **Integrar, no reemplazar.** El ERP sigue siendo dueño de la contabilidad; el CRM, del pipeline; el fabricante, del entitlement. El marketplace coordina y deja rastro.
4. **Supuestos tempranos, no tardíos.** La primera semana se dedica a descubrir sistemas de registro, volúmenes, restricciones fiscales y el alcance real del marketplace. Lo que no se confirme se escribe como riesgo, no se esconde.

---

## 3. Diagnóstico (días 1–10)

Objetivo: salir con un mapa de sistemas, un acuerdo de alcance y tres riesgos priorizados. No se escribe código de producción en esta ventana salvo correcciones menores.

| Actividad | Entregable | Con quién |
|---|---|---|
| Mapa de sistemas de registro: partner, producto, precio, inventario, orden, factura, suscripción | Diagrama de contexto con dueño, interfaz disponible (API, archivo, base de datos) y frecuencia de actualización | Dueño de ERP, CRM, integraciones y operación de fabricantes |
| Inventario de integraciones existentes y puntos de dolor | Lista priorizada de reprocesos (precio, stock, crédito, facturación, aprovisionamiento, renovaciones) | Equipo de operaciones y comercial |
| Confirmación del alcance real del marketplace y del usuario primario | Párrafo de alcance firmado con el sponsor; lista de lo que queda fuera | Sponsor y líder de producto |
| Restricciones de seguridad, datos, facturación electrónica y país | Lista de restricciones obligatorias y su impacto en el plan | Seguridad, finanzas, cumplimiento |
| Volumetría: resellers activos, SKUs, órdenes/día, asientos | Números base para dimensionar búsqueda, caché y partición | Operación y datos |
| Producto Progress/OpenEdge: versión, dueño, interfaces, restricciones | Ficha técnica y decisión del patrón de integración (`09` §8) | Dueño del legado y equipo de integración |

**Salida del diagnóstico:** actualización de los supuestos de este documento, riesgos con dueño y fecha de revisión, y propuesta de alcance de 90 días ajustada. Si el diagnóstico cambia el orden de los tramos, se cambia el plan, no se oculta.

---

## 4. Objetivos y métricas

### 4.1 Norte

Que un reseller autorizado pueda **ver solo lo que puede comprar, con un precio explicable, y convertir una cotización en una orden que no se pierde ni se duplica**.

### 4.2 Métricas de negocio y técnicas

| Dimensión | Métrica | Objetivo | Se mide con |
|---|---|---|---|
| Cobertura comercial | Resellers activos que ven catálogo y precio autorizado | 100 % de los resellers piloto | Consulta de autorizaciones y catálogo |
| Explicabilidad | Precios con `breakdown` y `priceCalculationId` | 100 % | Pricing Engine |
| Tiempo de cotización | Tiempo desde la solicitud hasta la cotización enviada | Línea base del diagnóstico y reducción acordada | Marca de tiempo de estados |
| Exactitud de stock | SKUs con ATP y `observedAt` | 100 % | `availability_promise` |
| Sin sobreventa | Reservas confirmadas por encima del ATP | 0 | CHECK e índice único, prueba de concurrencia |
| Sin pérdida de orden | Órdenes confirmadas sin evento en outbox | 0 (duro) | Conciliación outbox |
| Entrega de eventos | Lag del outbox p95 / máximo | < 5 s / < 60 s | `outbox_lag_seconds` |
| Operación de integración | DLQ abiertas en régimen | 0 | `dlq_size` |
| Reconciliación | Discrepancias abiertas > 24 h | 0 | Casos de operaciones |
| Facturación | Facturas cuadradas al centavo | 100 % | `sum(line.total) = invoice.total` |
| Suscripciones | `PROVISIONING_FAILED` sin alerta ni estado conocido | 0 | Evento y alerta |
| IA | Precios inventados en el golden set | 0 | Arnés de evaluación |

Los SLO completos, con definición y presupuesto de error, están en `05` §9.1. La meta a 90 días no es «tener 24 módulos»: es tener **el camino crítico en producción o listo para producción**, con el resto dimensionado y con gates de CI que lo defiendan.

---

## 5. Hoja de ruta por tramos

Supuesto de capacidad: 15 sesiones de 2 h por semana; 13 semanas ≈ 195 sesiones. El plan usa 160 sesiones y deja **35 sesiones (18 %) de holgura** para descubrimiento, retrabajo y ensayos (`06` §10).

| Tramo | Semanas | Etapas | Sesiones | Acumulado | Capacidad | Hito verificable |
|---|---|---|---|---|---|---|
| Días 1–21 | S1–S3 | E1–E4 | 39 | 39 | 45 | G0–G2: catálogo autorizado por partner, aislamiento y auditoría |
| Días 22–42 | S4–S6 | E5, E6 | 23 | 62 | 90 | G3: precio explicable y reserva que no sobrevende |
| Días 43–63 | S7–S9 | E7, E8, E9 | 37 | 99 | 135 | G4–G5: cotizar → ordenar → confirmar → facturar, extremo a extremo |
| Días 64–90 | S10–S13 | E10–E14 | 61 | 160 | 195 | G6–G8: suscripción, ERP con DLQ, copiloto evaluado, stack operable |
| Holgura | — | — | 35 | — | — | Descubrimiento, retrabajo, ensayos |

### 5.1 Días 1–21 — Fundaciones y red comercial

- **Qué se construye:** arnés de arquitectura y contrato de error (E1), identidad, autorización y auditoría encadenada (E4), red comercial: fabricantes, proveedores, clientes y contratos (E2), catálogo y publicación (E3).
- **Orden:** E1 → E4 → E2 → E3 (`06` §4). E4 va antes de E2 para que la red comercial nazca con JWT, `@Audited` y `403 NOT_AUTHORIZED`.
- **Cómo se prueba:** `mvn -o verify` con ArchUnit y PostgreSQL; `TenantIsolationTest` por endpoint; gate G1 con catálogo solo para partners autorizados.
- **Riesgo principal:** querer construir catálogo completo antes de tener identidad y autorización. Mitigación: el gate G2 no se negocia.

### 5.2 Días 22–42 — Precio y disponibilidad

- **Qué se construye:** Pricing Engine y descuentos (E5) e inventario y disponibilidad (E6): `PriceCalculation` con `inputsHash`, desglose de 7 pasos, libro de ATP, `StockReservation` con `CHECK` e índice único, backorder y barrido de expiración.
- **Cómo se prueba:** mismos insumos → mismo `inputsHash`; dos hilos por el último ATP → uno gana; reserva vencida → `EXPIRED` + `InventoryReleased`.
- **Riesgo principal:** que el precio se recalcule al ordenar o que el stock se prometa sin `observedAt`. Mitigación: congelar `quote_line.unit_price` y no aceptar ATP sin fuente.

### 5.3 Días 43–63 — Cotización, orden y facturación

- **Qué se construye:** carrito, cotización versionada e idempotencia HTTP (E7); orden, crédito y consistencia transaccional (E8); facturación (E9).
- **Cómo se prueba:** doble `POST /orders` con la misma clave → una orden; confirmar dos veces → `200` + `409`; `OrderConfirmed` → outbox → relay; factura `ISSUED` inmutable; pago parcial → `PARTIALLY_PAID`.
- **Hito de negocio:** cotizar, aprobar descuento, convertir en orden, confirmar con stock reservado y facturar. Cero sobreventa y cero órdenes duplicadas por reintento.
- **Riesgo principal:** convertir el marketplace en libro mayor. Mitigación: `external_ref` para la factura fiscal del ERP y regla escrita.

### 5.4 Días 64–90 — Suscripciones, integración y operación

- **Qué se construye:** suscripciones y renovaciones (E10), logística y RMA (E11), integración ERP/CRM/fabricantes con DLQ (E12), copiloto con evaluación (E13), CI/CD, observabilidad y runbooks (E14).
- **Cómo se prueba:** entitlements conciliados; `PROVISIONING_FAILED` sin factura; ERP caído no bloquea la orden; DLQ visible y replay idempotente; golden set en verde; `docker compose up` reproducible.
- **Hito de negocio:** suscripción con entitlement conciliado, ERP integrado con DLQ operable, copiloto con evals, stack operable.
- **Riesgo principal:** llegar a la integración sin contratos de eventos estables. Mitigación: el catálogo de eventos y el sobre se definen desde E1 (`02` §8, `03` §5.3).

---

## 6. Hitos de negocio

| Día | Qué puede hacer el negocio | Cómo se mide |
|---|---|---|
| 30 | Un reseller autorizado ve su catálogo, su contrato y un precio explicable | 100 % de precios con `breakdown`; 0 SKU no autorizados visibles |
| 60 | Cotizar, aprobar descuento, convertir en orden y confirmar con stock reservado | 0 sobreventa en prueba de concurrencia; 0 órdenes duplicadas por reintento |
| 90 | Suscripciones con entitlement conciliado, ERP integrado con DLQ operable, copiloto con evals | 0 `PROVISIONING_FAILED` sin alerta; 0 precios inventados en el golden set; outbox p95 < 5 s |

---

## 7. Cadencia y gobierno

| Ritmo | Qué ocurre | Salida |
|---|---|---|
| Diario (asíncrono) | Estado del día, bloqueos y siguiente movimiento | Nota de 5 líneas |
| Semanal (30 min) | Demo de lo que pasa el gate; revisión de riesgos y alcance | Acta con decisiones |
| Quincenal | Revisión de SLO y deuda declarada | Tablero y acciones |
| Mensual (steering) | Hito de negocio del tramo, presupuesto de error, cambios de alcance | Decisión documentada |

**Definición de terminado de cualquier incremento:** `mvn -o verify` verde contra PostgreSQL real, contrato OpenAPI actualizado, evento y pruebas definidos, documentación al día y deuda declarada como `TODO(WF-xx)` con el paquete que la paga (`06` §3.2).

**Gestión de cambios:** un cambio de alcance se anota con costo en sesiones y su efecto en el orden de sacrificio; no se acepta un «ya que estamos».

---

## 8. Riesgos y mitigaciones

| Riesgo | Señal temprana | Mitigación |
|---|---|---|
| Doble fuente de verdad entre marketplace y ERP | Dos números distintos para cupo, factura o stock | Mapa de sistemas de registro; libro local reconciliado; `ReconciliationMismatch` con dueño |
| Legado Progress/OpenEdge sin API | Solo hay acceso a base de datos | Patrón D de `09` §8: réplica de lectura o CDC, nunca escritura directa |
| Baja adopción de resellers | Consultas sin conversión a cotización | Piloto con 3–5 resellers; medir tiempo de cotización y fricción de autorizaciones |
| Facturación fiscal mal modelada | Facturas que no cuadran o notas crédito rechazadas | El ERP sigue siendo el emisor; `external_ref`; pruebas de redondeo al centavo |
| Copiloto sin evaluación | Demos que convencen pero no se pueden medir | Golden set y gates en CI antes de mostrar el copiloto a un usuario |
| Capacidad menor a la supuesta | Gates que se mueven sin terminar la etapa | Orden de sacrificio de §9; nunca se recorta E1–E8 |

---

## 9. Si la capacidad es menor: orden de sacrificio

Con menos de 15 sesiones por semana se recorta en este orden: **E13 → E11 → E12**, y nunca E1–E8. El camino que produce ingresos y las garantías de consistencia se protegen primero. Si el recorte alcanza a una etapa, se declara como diseñada con su paquete y su prueba, no se borra del mapa.

---

## 10. Guion de presentación de 10 minutos

1. **Diagnóstico (2 min):** qué duele hoy — precio que no se explica, stock prometido sin fuente, órdenes duplicadas por reintentos, renovaciones que se pierden.
2. **Apuesta (1 min):** un marketplace que coordina sin reemplazar; el ERP sigue siendo el libro mayor.
3. **Plan (3 min):** cuatro tramos, gates G0–G8, 160 sesiones con 35 de holgura; E1 → E4 → E2 → E3 y después el camino transaccional.
4. **Cómo se mide (2 min):** los hitos del día 30, 60 y 90 y los SLO de `05` §9.1.
5. **Riesgos y gobierno (1 min):** doble fuente de verdad, legado sin API, IA sin evals; cadencia semanal y steering mensual.
6. **Qué pido (1 min):** sponsor, dueños de sistemas, acceso a un reseller piloto y decisión sobre el alcance del primer tramo.

---

## 11. Límites de este plan

- No promete fechas: promete un orden, gates y un presupuesto de capacidad.
- No reemplaza el diagnóstico de la primera semana; si el diagnóstico contradice un supuesto, se actualiza el plan.
- No incluye comisiones y rebates, multi-región ni «exactly-once» (`06` §3.7); si entran, se dimensionan aparte.
- Los SLO son objetivos propuestos a validar con el negocio y con operación.
