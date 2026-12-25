# Módulo 7 — Plan de los primeros 90 días

## Diagnóstico, tramos verificables, métricas y gobierno para el rol de Senior Forward Deployed Engineer

> **Para qué sirve.** Es la respuesta a «¿qué harías en tus primeros 90 días?». No es una lista de tareas: es un plan con supuestos explícitos, hitos que se pueden verificar con un comando o un tablero, y un orden de sacrificio si la capacidad no alcanza. Se apoya en el horizonte ya dimensionado en `06_plan_implementacion_detallado.md` §10 y en las propiedades y SLO de `05_robustez.md`.

> **Regla de honestidad.** Los números de capacidad (15 sesiones por semana; 192 sesiones con el portal del reseller: 160 de backend y 32 de frontend; 20 % de holgura en 16 semanas o 11,8 % en 90 días con recorte) son un supuesto de planeación, no un compromiso de plazo. Todo lo que depende de sistemas de Nexsys (producto Progress, dueño del crédito, alcance real del marketplace) se marca como **hipótesis a confirmar en la primera semana**.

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

Supuesto de capacidad: 15 sesiones de 2 h por semana. Con el portal del reseller (`11_frontend_portal.md`) el plan son **192 sesiones**: 160 de backend (WF-01…WF-51) y 32 de frontend (FE-01…FE-08). En 13 semanas hay 195 sesiones; meter 192 deja 3 de holgura (1,5 %), que no es holgura. Por eso el plan de referencia es de **16 semanas (240 S de capacidad, 48 S de holgura = 20 %)**; el de 90 días exactos es el escenario B.

| Tramo | Semanas | Contenido | Sesiones | Acumulado | Capacidad | Hito verificable |
|---|---|---|---|---|---|---|
| S1–S3 | 1–3 | E1, E4, E2, FE-01 | 34 | 34 | 45 | G0, G2: identidad, red comercial y portal con login y roles |
| S4–S6 | 4–6 | E3, E5, FE-02 | 28 | 62 | 90 | G1, G3: catálogo autorizado y precio explicable en el portal |
| S7–S9 | 7–9 | E6, E7, FE-03, FE-04 | 27 | 89 | 135 | G4 parcial: carrito, cotización versionada y aprobación de descuento |
| S10–S12 | 10–12 | E8, E9, FE-05, FE-06 | 34 | 123 | 180 | G4, G5: orden y factura desde el portal |
| S13–S16 | 13–16 | E10–E14, FE-07, FE-08 | 69 | 192 | 240 | G6–G9: suscripción, integraciones, copiloto, operación y portal |
| Holgura | — | — | 48 | — | — | Descubrimiento, retrabajo, ensayos |

**Si el mandato son 90 días exactos (escenario B):** se difieren E13 (copiloto, 15 S) y E11 (logística, 5 S) al mes 4; quedan **172 S en 195 (holgura 23 = 11,8 %)**. El portal completo, hasta factura, entra. Meter las 192 en 195 (1,5 % de holgura) no se recomienda.

### 5.1 Semanas 1–3 — Fundaciones, red comercial y portal base

- **Qué se construye:** arnés de arquitectura y contrato de error (E1), identidad, autorización y auditoría encadenada (E4), red comercial: fabricantes, proveedores, clientes y contratos (E2), y la base del portal: Next.js + TypeScript, OIDC PKCE, BFF-lite con cookie `httpOnly`, `/me` y navegación por rol (FE-01).
- **Orden:** E1 → E4 → E2 (`06` §4); FE-01 en cuanto E4 expone `/me`. E4 va antes de E2 para que la red comercial nazca con JWT, `@Audited` y `403 NOT_AUTHORIZED`.
- **Cómo se prueba:** `mvn -o verify` con ArchUnit y PostgreSQL; `TenantIsolationTest` por endpoint; login OIDC y `403`/`404` con `code` y `correlationId` en el portal.
- **Riesgo principal:** querer construir catálogo completo antes de tener identidad y autorización. Mitigación: el gate G2 no se negocia.

### 5.2 Semanas 4–6 — Catálogo, precio y ficha

- **Qué se construye:** catálogo y publicación (E3), Pricing Engine y descuentos (E5) y la UI de catálogo, búsqueda, ficha de SKU y precio explicable (FE-02).
- **Cómo se prueba:** la búsqueda devuelve solo SKU autorizados; mismos insumos → mismo `inputsHash`; desglose de 7 pasos y `validUntil` visibles en el portal; `observedAt` en la disponibilidad.
- **Riesgo principal:** que el precio se muestre calculado en el cliente o sin vigencia. Mitigación: todo importe viene del API con su `priceCalculationId`.

### 5.3 Semanas 7–12 — Cotizar, ordenar, facturar y verlo en el portal

- **Qué se construye:** inventario y reservas (E6); carrito, cotización versionada e idempotencia HTTP (E7); orden, crédito y consistencia transaccional (E8); facturación (E9); y las pantallas de carrito y precio (FE-03), cotización y aprobación de descuento (FE-04), orden (FE-05) y factura (FE-06).
- **Cómo se prueba:** doble `POST /orders` con la misma clave → una orden; confirmar dos veces → `200` + `409`; `OrderConfirmed` → outbox → relay; factura `ISSUED` inmutable; pago parcial → `PARTIALLY_PAID`; E2E del flujo completo en el portal con `If-Match` e `Idempotency-Key`.
- **Hito de negocio:** cotizar, aprobar descuento, convertir en orden, confirmar con stock reservado y ver la factura desde el portal. Cero sobreventa y cero órdenes duplicadas por reintento.
- **Riesgo principal:** convertir el marketplace en libro mayor o la UI en un segundo motor de precio. Mitigación: `external_ref` para la factura fiscal del ERP y precios solo del API.

### 5.4 Semanas 13–16 — Suscripciones, integración, copiloto y operación del portal

- **Qué se construye:** suscripciones y renovaciones (E10), logística y RMA (E11), integración ERP/CRM/fabricantes con DLQ (E12), copiloto con evaluación (E13), CI/CD, observabilidad y runbooks (E14); E2E, accesibilidad y contrato de UI (FE-07) y operación del portal (FE-08).
- **Cómo se prueba:** entitlements conciliados; `PROVISIONING_FAILED` sin factura; ERP caído no bloquea la orden; DLQ visible y replay idempotente; golden set en verde; `docker compose up` con el portal; Playwright y axe en verde (G9).
- **Hito de negocio:** suscripción con entitlement conciliado, ERP integrado con DLQ operable, copiloto con evals, portal operable y stack reproducible.
- **Riesgo principal:** llegar a la integración sin contratos de eventos estables o dejar el portal para el final. Mitigación: el catálogo de eventos y el sobre se definen desde E1 (`02` §8, `03` §5.3) y FE se intercala desde la semana 2.

---

## 6. Hitos de negocio

| Día | Qué puede hacer el negocio | Cómo se mide |
|---|---|---|
| 30 | Un reseller autorizado entra al portal, ve su red y su contrato | Login OIDC; 403/404 con `code` y `correlationId`; 100 % de rutas por rol |
| 60 | Ve su catálogo autorizado y un precio explicable en el portal | 100 % de precios con `breakdown`; 0 SKU no autorizados visibles; `observedAt` en toda la disponibilidad |
| 90 | Cotiza, aprueba descuento, convierte en orden y ve su factura desde el portal | 0 sobreventa en prueba de concurrencia; 0 órdenes duplicadas por reintento; `sum(line.total) = invoice.total` |
| 112 | Suscripciones con entitlement conciliado, ERP con DLQ operable, copiloto con evals, portal operable | 0 `PROVISIONING_FAILED` sin alerta; 0 precios inventados en el golden set; outbox p95 < 5 s; Playwright y axe en verde |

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
| Deriva entre API y UI | El OpenAPI cambia y el portal falla | Tipos generados desde `docs/api/openapi.json` en CI; el build falla si el contrato cambia |
| Token del usuario expuesto | Token en `localStorage` o en la URL | Cookie `httpOnly`/`Secure`/`SameSite` vía BFF-lite; CSP estricta; prueba que busca `localStorage` en el bundle |
| Portal que llega tarde | Backend listo sin interfaz | FE intercalado desde la semana 2; G9 en el gate de demo |
| Capacidad menor a la supuesta | Gates que se mueven sin terminar la etapa | Orden de sacrificio de §9; nunca se recorta E1–E8 ni FE-01…FE-06 |

---

## 9. Si la capacidad es menor: orden de sacrificio

Con menos de 15 sesiones por semana se recorta en este orden: **E13 → E11 → E12**, y nunca E1–E8 ni el portal del reseller (FE-01…FE-06). Si el horizonte es de 90 días exactos con una sola persona, el propio escenario B de §5 ya difiere E13 y E11 para dejar 23 S de holgura. El camino que produce ingresos y las garantías de consistencia se protegen primero. Si el recorte alcanza a una etapa, se declara como diseñada con su paquete y su prueba, no se borra del mapa.

---

## 10. Guion de presentación de 10 minutos

1. **Diagnóstico (2 min):** qué duele hoy — precio que no se explica, stock prometido sin fuente, órdenes duplicadas por reintentos, renovaciones que se pierden.
2. **Apuesta (1 min):** un marketplace que coordina sin reemplazar; el ERP sigue siendo el libro mayor.
3. **Plan (3 min):** 192 sesiones (160 de backend + 32 de portal), gates G0–G9; con una sola persona: 16 semanas con 48 S de holgura o 90 días difiriendo E13 y E11; E1 → E4 → E2 → E3 y el portal intercalado desde la semana 2.
4. **Cómo se mide (2 min):** los hitos del día 30, 60, 90 y 112, y los SLO de `05` §9.1.
5. **Riesgos y gobierno (1 min):** doble fuente de verdad, legado sin API, IA sin evals; cadencia semanal y steering mensual.
6. **Qué pido (1 min):** sponsor, dueños de sistemas, acceso a un reseller piloto y decisión sobre el alcance del primer tramo.

---

## 11. Límites de este plan

- No promete fechas: promete un orden, gates y un presupuesto de capacidad.
- No reemplaza el diagnóstico de la primera semana; si el diagnóstico contradice un supuesto, se actualiza el plan.
- No incluye comisiones y rebates, multi-región ni «exactly-once» (`06` §3.7); si entran, se dimensionan aparte.
- El frontend de este plan es solo el **portal del reseller** (FE-01…FE-08, `11_frontend_portal.md`); consola de operaciones, copiloto en UI, suscripciones y logística en pantalla quedan para después del primer corte.
- Los SLO son objetivos propuestos a validar con el negocio y con operación.
