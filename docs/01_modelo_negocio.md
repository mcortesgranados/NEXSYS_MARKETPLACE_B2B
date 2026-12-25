# Módulo 1 — Modelo de negocio, actores y procesos comerciales
## Base para diseñar el Marketplace B2B de Nexsys

> **Uso en entrevista:** este documento es para entender el negocio, no para recitarlo. La meta es poder dibujar el mapa de actores y explicar dos flujos —hardware y suscripción cloud— en menos de cinco minutos, distinguiendo hechos públicos de supuestos que hay que confirmar.

---

## 1. Nexsys en una frase

**Nexsys es un mayorista de valor agregado (VAD) que conecta fabricantes de tecnología con una red de socios de negocio —resellers, VARs, ISVs e integradores— para llevar software, hardware y servicios cloud al mercado empresarial latinoamericano.**

No es, en su operación de distribución, una tienda que le vende directamente al consumidor final. Su cliente comercial es el canal; el cliente final aparece muchas veces como "end user" del reseller, con implicaciones de licenciamiento, territorio, renovación y confidencialidad.

Hechos públicos relevantes:

- Fundada en 1989; se presenta como el primer mayorista de valor agregado en soluciones de TI de Latinoamérica.
- Declara relación con más de 50 fabricantes.
- Su cadena de distribución incluye resellers, VARs, ISVs e integradores de sistemas.
- Ya operan el **Nexsys CSP Store / Marketplace**, donde canales registrados compran productos y servicios cloud por suscripción mensual o anual.
- En el marketplace de Adobe documentan línea de crédito, facturación en USD, una factura por orden de compra, cargos proporcionales, cancelaciones, renovaciones automáticas y compromisos trienales.

**Conclusión para la entrevista:** el reto probablemente es **evolucionar una plataforma B2B existente y conectarla mejor con el ecosistema**, no inventar un "Amazon de tecnología". Esa diferencia es la que separa a un candidato que entendió el negocio de uno que solo sabe hacer CRUD.

---

## 2. Qué significa "de valor agregado"

Un distribuidor logístico mueve cajas. Un VAD reduce la fricción comercial, técnica y financiera para que el canal venda.

| Función | Distribuidor logístico | Nexsys como VAD |
|---|---|---|
| Compra y venta | Sí | Sí |
| Inventario y entrega | Sí | Sí, además de drop-ship según fabricante |
| Crédito al canal | Limitado | Línea de crédito y apoyo financiero |
| Habilitación | No | Capacitación comercial, técnica y gerencial |
| Demanda | No | Marketing, eventos, campañas, generación de demanda |
| Preventa | No | Apoyo en pruebas de concepto y cierre |
| Portafolio | Catálogo acotado | Múltiples fabricantes y soluciones integradas |
| Relación con el canal | Transaccional | Relación comercial y programa de socios |

**Implicación de producto:** el marketplace no solo debe "tomar pedidos". Debe ayudar al reseller a **vender**: descubrir, comparar, cotizar, conocer disponibilidad, aprovechar programas y dar seguimiento. El catálogo es una herramienta comercial, no una tabla de productos.

---

## 3. Mapa de valor

```mermaid
flowchart LR
    M["Fabricante<br/>Microsoft, Adobe, HP, Lenovo, etc."]
    N["Nexsys<br/>Mayorista de valor agregado"]
    R["Reseller / VAR<br/>ISV / Integrador"]
    E["Cliente final<br/>Empresa o entidad"]
    L["Logística<br/>bodega, transportadora, drop-ship"]
    ERP["ERP / Facturación<br/>crédito, inventario, contabilidad"]
    CRM["CRM<br/>cuentas, oportunidades, renovaciones"]
    P["Sistemas legados<br/>p. ej. Progress: a confirmar"]
    IDP["Identidad<br/>empleados y socios"]

    M -->|"Portafolio, programas, price lists,<br/>APIs/portales, inventario o entitlements"| N
    N -->|"Catálogo, precio del canal, crédito,<br/>cotización, factura, soporte"| R
    R -->|"Solución integrada, licencias,<br/>servicios, factura al cliente"| E
    R -->|"Órdenes, pagos, sell-out"| N
    N -->|"Órdenes de compra, pagos, sell-in"| M

    N <--> ERP
    N <--> CRM
    N <--> P
    N <--> L
    N <--> IDP
```

**Lo que hace Nexsys:** orquesta la relación. **Lo que hace el marketplace:** digitalizar y acelerar esa orquestación, no sustituir al ERP, al CRM ni al portal del fabricante.

---

## 4. Actores, intereses y relaciones

| Actor | Qué quiere | Qué aporta | Qué no debe ver | Relación con el marketplace |
|---|---|---|---|---|
| **Fabricante** | Colocación, cumplimiento de programa, sell-out, marca, forecast | Portafolio, price list, MDF, capacitación, APIs/portales, stock, entitlements | Datos comerciales sensibles de otros fabricantes; información competitiva | Provee catálogo, precios base, reglas de programa y aprovisionamiento |
| **Nexsys (distribuidor)** | Margen, rotación, crédito sano, adopción del canal, cumplimiento de commitments | Acceso al canal, crédito, logística, preventa, marketing, licenciamiento | No aplica | Opera el marketplace; define precios de canal, reglas y aprobaciones |
| **Reseller / VAR** | Precio competitivo, disponibilidad, velocidad de cotización, margen, soporte | Relación con el cliente final, servicios, demanda | Precio de otros resellers, costo de Nexsys, datos de otros clientes | **Comprador principal** y tenant del marketplace |
| **ISV / Implementador** | Licencias embebidas, suscripciones, soporte de desarrollo | Software o aplicación que arrastra licencias y servicios | Igual que reseller | Compra y revende; puede necesitar integración para aprovisionar embedded |
| **Integrador de sistemas** | Solución completa, garantías, plazos, soporte | Proyecto, implementación, relación con cliente | Igual que reseller | Compra hardware/software/servicios para proyectos |
| **Cliente final / end user** | Que la solución funcione, soporte, precio final, continuidad | Consumo, renovación, marca | Precio mayorista de Nexsys y margen del reseller | Puede aparecer como "end user" para licenciamiento, garantía o elegibilidad; no necesariamente tiene login |
| **Proveedor logístico** | Volumen, entregas a tiempo, información correcta | Transporte, bodegaje, última milla, evidencia de entrega | Datos financieros del cliente | Recibe datos de envío; devuelve tracking, POD y novedades |
| **Área financiera / crédito** | Cobrar, controlar riesgo, cumplir políticas | Línea de crédito, facturación, cobranza | No aplica | Define cupo, bloquea órdenes, emite facturas, aplica pagos |
| **ERP / facturación** | Integridad contable y fiscal | Órdenes de venta, inventario, facturas, cartera | No aplica | Sistema de registro financiero; el marketplace integra |
| **CRM** | Pipeline, relación, renovaciones, actividad comercial | Cuenta, contacto, oportunidad, historial | No aplica | Recibe oportunidades y actividades; puede originar cotizaciones |
| **Identidad corporativa** | Acceso seguro y trazable | Autenticación, federación, grupos | No aplica | Autentica empleados y, si aplica, usuarios externos del canal |
| **Auditoría / cumplimiento** | Evidencia, políticas, regulación | Reglas y controles | No aplica | Revisa quién hizo qué, con qué precio, en qué momento |

### Distinción crítica: comprador, usuario y cliente final

- **Comprador:** la cuenta del reseller que compra a Nexsys. Es el sujeto de crédito y el dueño de la orden.
- **Usuario:** una persona dentro del reseller que inicia sesión. Puede tener rol de comprador, aprobador, vendedor, administrador o consulta.
- **Cliente final / end user:** la empresa para la que el reseller compra. Puede ser un atributo de la orden o una entidad separada para licenciamiento, garantía o renovación.
- **Pagador:** normalmente el reseller. En algunos modelos puede haber pago del cliente final o financiación; no asumir.

**Regla de oro:** el mismo cliente final puede ser atendido por dos resellers distintos. El marketplace no debe filtrar información entre ellos ni permitir que un reseller vea el precio o el historial de otro.

---

## 5. Dos flujos económicos que no se modelan igual

### 5.1 Hardware

Ejemplo: 50 portátiles empresariales.

```mermaid
sequenceDiagram
    actor R as Reseller
    participant MP as Marketplace
    participant PR as Pricing / Inventory
    participant ERP as ERP
    participant M as Fabricante
    participant L as Logística

    R->>MP: Busca laptop 16 GB / 512 GB SSD
    MP->>PR: Consulta catálogo, precio del partner y ATP
    PR-->>MP: Precio, moneda, vigencia, disponibilidad y fuente
    MP-->>R: Resultados y alternativas
    R->>MP: Solicita cotización por 50 unidades
    MP->>MP: Versiona cotización, aplica descuentos y aprobaciones
    MP-->>R: Cotización con vigencia
    R->>MP: Emite orden de compra
    MP->>ERP: Valida crédito y crea orden de venta
    ERP->>M: Orden de compra / solicitud de stock o drop-ship
    M-->>L: Despacho
    L-->>ERP: Tracking, seriales, POD
    ERP-->>MP: Estado y factura
    MP-->>R: Estado de orden y factura
```

**Dinero:** reseller paga a Nexsys; Nexsys paga al fabricante. **Documentos:** cotización → orden de compra del reseller → orden de venta → orden de compra al fabricante → guía/remisión → factura → pago.

**Complejidades:** stock comprometido, backorder, asignación por fabricante, seriales, garantía, fletes, devoluciones, faltantes, entregas parciales, precio vigente al momento de la orden y no al de la búsqueda.

### 5.2 Suscripción cloud

Ejemplo: Microsoft 365, Adobe Creative Cloud, Autodesk, Kaspersky MSP.

```mermaid
sequenceDiagram
    actor R as Reseller
    participant MP as Marketplace
    participant SUB as Subscription / Entitlement
    participant FIN as Crédito / Facturación
    participant M as Portal o API del fabricante

    R->>MP: Ordena 100 asientos, término 12 meses
    MP->>FIN: Valida línea de crédito y condiciones
    MP->>SUB: Crea suscripción
    SUB->>M: Aprovisiona / activa licencias
    M-->>SUB: Entitlement ID, estado, fecha de renovación
    SUB-->>MP: Suscripción activa
    MP-->>R: Confirmación y acceso
    Note over SUB,FIN: Durante el término hay altas, bajas,<br/>cambios de asiento, prorrateo y renovación
    FIN->>R: Factura mensual o anual según contrato
    M-->>SUB: Reporte de consumo / reconciliación
    SUB->>FIN: Ajustes, prorrateo, renovación o cancelación
```

**Dinero:** el fabricante factura a Nexsys; Nexsys factura al reseller, muchas veces contra línea de crédito y con corte mensual. El reseller a su vez factura al cliente final.

**Complejidades:** el "producto" es un derecho de uso con término, no una caja. Hay prorrateo, mínimos, compromisos, renovación automática, ventana de cancelación, cambios de asiento, elegibilidad del partner, territorio, segmento y reconciliación con el fabricante.

### Comparación

| Dimensión | Hardware | Suscripción cloud |
|---|---|---|
| Unidad de inventario | Unidad física / serial / lote | Asiento, licencia o capacidad |
| Disponibilidad | Stock, ATP, tránsito | Capacidad, entitlement, reglas del fabricante |
| Precio | Lista, descuento, flete, impuestos | Por asiento, término, nivel, compromiso |
| Tiempo | Entrega puntual | Activación y vigencia |
| Facturación | Por despacho / orden | Recurrente, penalizada por fechas |
| Ciclo de vida | Compra, entrega, garantía, RMA | Alta, cambio, renovación, cancelación |
| Obligación | Inventario y cartera | Commitments, ingresos diferidos, renovaciones |
| Riesgo principal | Stock y logística | Churn, cambio de asientos, reconciliación |

**Error común:** modelar una suscripción como un "producto" con `precio` y `cantidad`. En realidad es un contrato con periodo, cantidad variable y reglas de facturación.

---

## 6. Procesos comerciales de punta a punta

| # | Proceso | Disparador | Pasos clave | Salida | Sistemas | Controles |
|---|---|---|---|---|---|---|
| 0 | Onboarding del partner | Un reseller solicita acceso | Validar existencia, programa, certificaciones, territorio, datos fiscales, crédito, usuarios | Tenant activo, condiciones comerciales, cupo | CRM, ERP, identidad, marketplace | KYC, documentos, aprobación, segregación de funciones |
| 1 | Descubrimiento | El reseller busca una solución | Búsqueda, filtros, comparación, documentos, compatibilidad | Productos candidatos | Catálogo, búsqueda, PIM | Catálogo vigente, atributos correctos |
| 2 | Configuración y precio | El reseller elige cantidad, término o configuración | Reglas de precio, descuentos, moneda, impuestos, disponibilidad | Precio explicado con vigencia | Pricing, inventario, contratos | Precio autorizado, confidencialidad, vigencia |
| 3 | Cotización | El reseller pide una oferta | Crear versión, aplicar reglas, aprobar excepciones, enviar | Cotización inmutable y versionada | Marketplace / CRM | Aprobación por margen y descuento; expiración |
| 4 | Orden | El reseller acepta y envía PO | Idempotencia, crédito, disponibilidad, creación de orden | Orden confirmada o rechazada | OMS, ERP, crédito | Cupo, duplicidad, fraude, aprobación |
| 5 | Fulfillment | La orden se confirma | Asignar stock, comprar al fabricante, despachar, instalar o aprovisionar | Entrega o entitlement | ERP, WMS, fabricante, logística | Seriales, segregación, evidencia |
| 6 | Facturación y cobranza | Se entrega o se cumple hito | Facturar, aplicar pagos, gestionar vencimientos | Factura, cartera, recaudo | ERP / facturación | Impuestos, moneda, conciliación |
| 7 | Ciclo de vida de suscripción | Alta, cambio, renovación, cancelación | Aprovisionar, prorratear, renovar, conciliar | Suscripción activa o terminada | Subscription, fabricante, finanzas | Fechas, compromisos, ventanas, aprobaciones |
| 8 | Postventa y reconciliación | Devolución, garantía, diferencia, rebate | RMA, nota crédito, ajuste, reporte de sell-out | Caso cerrado y conciliado | CRM, ERP, logística, fabricante | Plazos, evidencia, autorización |

**Observación de arquitectura:** los procesos 0, 4, 5, 6 y 7 son los que más fallan por integración y estado. El catálogo es visible, pero el dinero y el cumplimiento están en los bordes.

---

## 7. Reglas de negocio que el software debe hacer cumplir

Estas reglas son material de entrevista. Cada una debe poder traducirse a una invariante, una validación, una transacción o un evento.

1. **El comprador es el reseller; el cliente final es un contexto.** La cuenta, el crédito y la orden pertenecen al reseller. El end user se modela cuando el fabricante, el licenciamiento o la garantía lo exigen.
2. **El precio es una función, no un campo.** Depende de partner, fabricante, SKU, cantidad, término, fecha, contrato, promoción, moneda y canal. Debe ser reproducible y explicable.
3. **El precio es confidencial por tenant.** Un reseller no puede ver ni inferir el precio, volumen o cartera de otro.
4. **La cotización es una foto inmutable y versionada.** Puede expirar; no se edita silenciosamente. Si cambia una condición, se crea otra versión.
5. **Cotizar no es ordenar.** Una cotización no reserva crédito ni stock de forma permanente. La orden vuelve a validar precio, disponibilidad y crédito.
6. **El crédito es una restricción transaccional.** La orden consume cupo; una cancelación lo libera; una factura vencida puede bloquear nuevas órdenes. El cálculo debe ser atómico y auditable.
7. **El inventario no es un número.** Es una posición con estados: disponible, reservado, asignado, en tránsito, backorder, comprometido. El ATP debe incluir fecha y fuente.
8. **La disponibilidad tiene timestamp y origen.** "Hay stock" sin "cuándo" y "según quién" no sirve para vender.
9. **En cloud, la disponibilidad es entitlement/capacidad, no bodega.** La unidad es asiento, licencia o capacidad; el aprovisionamiento es una llamada al fabricante, no un despacho.
10. **La suscripción es tiempo, no cantidad.** Las fechas gobiernan prorrateo, renovación, cancelación y facturación. Los cálculos deben usar fechas efectivas y zona horaria definida.
11. **Los compromisos son pasivos.** Un 3YC, un mínimo anual o una renovación comprometida deben registrarse y monitorearse; no son solo una línea de orden.
12. **La relación orden–factura–entrega no es 1:1 universal.** Una orden puede tener entregas parciales, una entrega puede agrupar varias órdenes y el fabricante puede imponer una factura por PO. El modelo debe soportar la regla sin asumirla.
13. **Los comandos son idempotentes.** Un reintento de orden, pago o webhook no puede duplicar una orden, una factura o una licencia. La clave de idempotencia forma parte del contrato.
14. **Los webhooks se verifican y se deduplican.** Firma, timestamp, replay, orden de llegada y evento fuera de secuencia son parte del diseño.
15. **La seguridad es por tenant, rol y atributo.** No basta `tenant_id`; se necesita autorización a nivel de recurso, fila y campo (precio, costo, margen, datos del cliente final).
16. **Las reglas de programa del fabricante son duras.** Certificación, territorio, segmento gobierno, autorización de marca y elegibilidad pueden impedir la venta aunque el cliente quiera comprar.
17. **Los descuentos se apilan con precedencia y techo.** Lista, descuento de partner, volumen, promoción, contrato, deal registration y excepción deben tener orden, vigencia y aprobación.
18. **La moneda y el redondeo son de primera clase.** Toda cantidad monetaria necesita moneda, escala y regla de redondeo. No se usa `double` para dinero.
19. **La IA no decide datos transaccionales.** Puede interpretar, buscar, resumir, explicar y proponer; el precio, stock, crédito, descuento y estado salen de sistemas autorizados.
20. **Todo se audita.** Quién, qué, cuándo, desde dónde, con qué versión de precio, con qué aprobación y con qué correlación de extremo a extremo.

---

## 8. Sistemas de registro: propuesta para validar

No se debe asumir que el marketplace es dueño de todo. El primer trabajo de un Forward Deployed Engineer es mapear quién manda en cada dato.

| Dominio | Fuente de verdad propuesta | Rol del marketplace | Riesgo si se confunde |
|---|---|---|---|
| Partner y contactos | CRM; datos fiscales y crédito en ERP | Consume y muestra una vista comercial | Dos clientes duplicados, cupo incorrecto |
| Producto y catálogo | PIM / catálogo central; enriquece datos del fabricante | Publica, busca, compara y versiona | SKU duplicados, atributos inconsistentes |
| Precio de lista y condiciones | ERP / contratos / portales de fabricante | Calcula, explica y aplica reglas | Precio obsoleto o fuga de margen |
| Inventario y ATP | ERP / WMS / feed del fabricante | Consulta, reserva lógicamente y muestra vigencia | Sobreventa o bloqueo de stock |
| Cotización | Marketplace (autoservicio) o CRM (venta asistida) | Versiona, aprueba y convierte | Cotizaciones duplicadas o sin trazabilidad |
| Orden | OMS / ERP | Captura, valida y orquesta | Órdenes huérfanas o dobles |
| Factura | ERP / facturación electrónica | Consulta estado y comparte | El marketplace intenta ser contabilidad |
| Suscripción y entitlement | Servicio de suscripción + portal del fabricante | Gestiona ciclo de vida y concilia | Renovaciones perdidas, cargos incorrectos |
| Oportunidad y renovación | CRM | Crea oportunidad y registra actividad | Pipeline invisible para ventas |
| Autenticación | IdP corporativo / federación | Autoriza por rol y tenant | Acceso cruzado entre socios |
| Auditoría | Log de auditoría inmutable / SIEM | Emite eventos y evidencia | Incidente sin trazabilidad |

**En entrevista:** "No propongo reemplazar el ERP ni el CRM. Propongo que el marketplace sea dueño de la experiencia de descubrimiento, pricing de canal, cotización y captura de orden, y que el ERP siga siendo Dueño del crédito, inventario contable, facturación y libros. Las fronteras se validan con el negocio."

---

## 9. Bounded contexts

### Core (diferenciadores)

- **Catálogo comercial:** productos, SKUs, atributos, documentos, equivalencias, bundles, disponibilidad por programa.
- **Pricing & Promotions:** motor de reglas, price books, contratos, descuentos, monedas, explicación.
- **Sales / Quoting:** carrito, cotización, versiones, aprobaciones, propuesta comercial.
- **Order Management:** captura, idempotencia, estado, coordinación de fulfillment.
- **Subscriptions & Entitlements:** términos, asientos, prorrateo, renovaciones, compromisos.
- **Partner Commerce:** onboarding, condiciones, crédito, permisos, segmentación.

### Supporting (habilitadores)

- **Inventory & Availability:** ATP, reservas, inbound, backorder.
- **Billing Integration:** facturación, notas crédito, conciliación (no el libro mayor).
- **ERP Integration / CRM Integration / Manufacturer Integration:** adaptadores, contratos, mapeos, reintentos.
- **Logistics Coordination:** envíos, seriales, POD, RMA.
- **AI Copilot:** interpretación, búsqueda híbrida, tool calling, resumen, siguiente acción.

### Generic (comprar o integrar)

- Identidad y acceso.
- Gestión de secretos.
- Notificaciones.
- Almacenamiento de documentos.
- Búsqueda.
- Observabilidad.
- Auditoría.

### Decisión de construcción

**Construir** catálogo comercial, pricing, cotización, orden y suscripciones. **Integrar** ERP, CRM, facturación, logística y portales de fabricante. **Comprar/integrar** identidad, búsqueda, observabilidad y secretos.

> Esta clasificación es de negocio (core / supporting / generic). Los nombres canónicos de los paquetes del monolito son `tenancy`, `identity`, `network`, `catalog`, `pricing`, `inventory`, `sales`, `ordering`, `billing`, `subscriptions`, `logistics`, `integration`, `audit` y `shared` (`06` §3.6).

---

## 10. Fases de construcción y evolución

### Las 4 macro-fases (lo que se construye, en orden)

| Fase | Módulos (mapa de `02` §3) | Etapas y paquetes (`06`) | Migraciones |
|---|---|---|---|
| 1 — Fundaciones comerciales | 1, 2, 3, 4, 5, 8, 19, 23, 24 (9) | E1–E4 · WF-01…14 | V1–V8 |
| 2 — Motor transaccional | 6, 7, 9, 10, 11, 12, 13, 14 (8) | E5–E8 · WF-15…30 | V9–V14 |
| 3 — Ingresos recurrentes y cumplimiento | 15, 16, 17, 18, 20, 21, 22 (7) | E9–E12 · WF-31…43 | V15–V18 |
| 4 — Inteligencia y operación | transversales: copiloto, MCP, RAG, CI/CD, observabilidad, K8s | E13–E14 · WF-44…51 | — |

**La Fase 1 no es «cotizar y ordenar».** Cotizar y ordenar exige pricing, inventario, carrito, cotización y orden, que son la Fase 2. La Fase 1 entrega la base de confianza: quién compra, qué puede comprar, a qué precio de lista y con qué contrato. La descomposición ejecutable (sesiones, gates, pruebas) está en `06_plan_implementacion_detallado.md`.

### Hoja de ruta más allá de los 24 módulos

Lo que no tiene módulo en el mapa y queda **fuera del plan base** hasta que el negocio lo confirme (`06` §3.7): comisiones, rebates y deal registration; multi-país con reglas fiscales propias (el multi-moneda y las tasas de impuesto sí entran en WF-18); marketplace de servicios; recomendación proactiva de IA más allá del copiloto. La evolución dentro de los 24 módulos (más fabricantes, más nodos, más adaptadores, extracción de servicios) sigue las señales de `03` §8.4.

**Por qué este orden:** primero se estabiliza el camino transaccional que produce ingresos. Después se amplía el ciclo de vida, la red de actores y la operación. El alcance total es el marketplace completo; las fases solo definen el orden de construcción.

---

## 11. Indicadores

### Negocio

- Tiempo medio de cotización (de solicitud a cotización enviada).
- Tasa de conversión cotización → orden.
- Porcentaje de órdenes sin retrabajo manual.
- Porcentaje de cotizaciones con excepción de precio.
- Cobertura de catálogo por fabricante y país.
- Exactitud de disponibilidad prometida vs. entregada.
- Tasa de renovación de suscripciones.
- Adopción: resellers activos / resellers habilitados.
- GMV, margen bruto y días de cartera.
- Porcentaje de holds de crédito y tiempo de liberación.

### Técnicos

- p95 de búsqueda, pricing y creación de orden.
- Tasa de éxito y latencia de integraciones.
- Porcentaje de comandos idempotentes rechazados por duplicado.
- Lag de eventos y backlog del outbox.
- Cantidad de mensajes en DLQ y tiempo de resolución.
- Disponibilidad de servicios críticos y MTTR.
- Cobertura de pruebas en dominio y contratos.
- Incidentes de seguridad y accesos denegados.

### IA

- Exactitud de interpretación de intención.
- Exactitud de selección de herramienta.
- Tasa de respuestas con datos verificables.
- **Tasa de invención de precio/stock/estado: objetivo 0.**
- Tasa de respuestas que requieren corrección humana.
- Tiempo ahorrado por cotización asistida.
- Costo por conversación y latencia p95.
- Cobertura del set de evaluación y regresión.

---

## 12. Preguntas de descubrimiento para la entrevista

| Pregunta | Qué revela |
|---|---|
| ¿El Marketplace es CSP Store, el marketplace Adobe, un catálogo de hardware o una plataforma nueva? | Alcance real y punto de partida. |
| ¿Quién es el usuario primario y qué decisiones toma en cada sesión? | Modelo de experiencia y permisos. |
| ¿Qué sistemas son dueños de precio, stock, crédito, orden, factura y suscripción? | Fronteras y riesgo de integración. |
| ¿Dónde se pierde más tiempo hoy: buscar, cotizar, aprobar, comprar o renovar? | Prioridad de la primera fase. |
| ¿Qué porcentaje de la operación es hardware vs. cloud vs. software perpetuo? | Modelo de datos y ciclo de vida. |
| ¿Cómo se aprueban descuentos y excepciones? ¿Quién tiene la última palabra? | Reglas y human-in-the-loop. |
| ¿Qué ocurre cuando un fabricante no tiene stock o falla su API? | Reintentos, fallback y consistencia. |
| ¿Qué pasó en el último incidente de precio, stock o facturación? | Dolor real y lección de arquitectura. |
| ¿Qué restricciones hay de país, datos, seguridad y facturación electrónica? | Requisitos no funcionales. |
| ¿Qué producto Progress existe, quién lo mantiene y qué interfaces tiene? | Realidad del legado, no suposición. |
| ¿Cómo se mide el éxito del Marketplace en 90 días y en 12 meses? | Criterio de priorización. |

---

## 13. Errores comunes que delatan a un mal candidato

1. Decir "un marketplace es un e-commerce con varias tiendas". No es eso: aquí el cliente es un canal y el modelo es mayorista.
2. Proponer microservicios antes de entender el dominio.
3. Poner el precio como columna de `Producto`.
4. Ignorar crédito, aprobaciones y confidencialidad.
5. Modelar suscripciones como productos físicos.
6. Suponer que el marketplace debe reemplazar al ERP.
7. Confundir orden con factura y factura con pago.
8. Tratar "multi-tenant" como un `WHERE tenant_id = ?`.
9. Decir "la IA consulta la base de datos y calcula" sin control ni auditoría.
10. No preguntar por Progress, por el sistema actual ni por el equipo.

---

## 14. Cómo explicarlo en 90 segundos

> "Nexsys es un mayorista de valor agregado. Su cliente no es el consumidor final: es el reseller, el VAR, el ISV o el integrador. Nexsys les da acceso a más de 50 fabricantes, crédito, preventa, capacitación y logística. Por eso el marketplace no es una tienda retail: es una plataforma de habilitación comercial para el canal.
>
> El negocio tiene dos lógicas muy distintas. En hardware, la unidad es el equipo o el serial; el flujo es cotización, orden, asignación de stock, despacho, factura y garantía. En cloud, la unidad es el asiento o entitlement; el flujo es suscripción, aprovisionamiento, prorrateo, renovación y conciliación. Modelar ambos como 'producto + precio + cantidad' sería un error.
>
> Mi experiencia fuerte es backend Java/Spring Boot, integraciones, OAuth2/JWT, Kafka, MySQL, AWS y automatización con IA. No he construido un marketplace completo, y no lo voy a presentar como si lo hubiera hecho. Lo que sí puedo aportar es la capacidad de mapear el dominio, diseñar el núcleo transaccional, integrar los sistemas que ya existen y llevar un marketplace completo por fases a producción con métricas y gobernanza de IA.
>
> Mi primera propuesta sería preguntar qué sistemas mandan en precio, stock, crédito, orden y factura; y empezar por un núcleo transaccional sólido para evolucionar desde ahí a todos los módulos del marketplace, sin dejar el alcance total fuera del diseño."

---

## 15. Ejercicio de alineación

No avances al modelo de datos sin responder esto. No hay una respuesta "correcta" todavía; quiero ver razonamiento.

### Tarea 1 — Explicar la diferencia

En 8–10 líneas, explica a un CTO por qué el marketplace de Nexsys **no** debe diseñarse como un e-commerce de consumidor. Menciona al menos: cliente/reseller, cliente final, crédito, confidencialidad y dos flujos distintos.

### Tarea 2 — Trazar dos flujos

Elige un producto físico (por ejemplo, 50 portátiles) y una suscripción cloud (por ejemplo, 100 asientos de Microsoft 365 o Adobe). Para cada uno, escribe:

- Actores que intervienen.
- Documentos o entidades que se crean.
- Quién es dueño de cada dato.
- Qué evento dispara el siguiente paso.
- Dónde puede fallar y cómo se recupera.

### Tarea 3 — Priorizar la primera fase de un marketplace completo

Responde: si tuvieras 8 semanas y un equipo pequeño para construir el marketplace completo, ¿qué implementarías primero y cómo ordenarías el resto de módulos? ¿Qué entregarías en la primera fase y qué dejarías explícitamente para las siguientes?

### Cómo se evalúa

- **3/4:** distingue reseller de cliente final; separa hardware de suscripción; identifica crédito y confidencialidad; propone un alcance pequeño con razón comercial.
- **2/4:** describe actores, pero mezcla flujos o propone demasiado alcance.
- **1/4:** habla de "marketplace" genérico o empieza por tecnología.

---

## 16. Fuentes

Consultadas el 23 de diciembre de 2026:

- [Nexsys — Quiénes somos](https://nexsysla.com/co/quienes-somos/)
- [Nexsys — Nuestra historia](https://nexsysla.com/co/quienes-somos/nuestra-historia/)
- [Nexsys — Marketplace, preguntas frecuentes](https://nexsysla.com/co/centro-de-ayuda/preguntas-frecuentes/marketplace/)
- [Nexsys — Condiciones comerciales Marketplace Adobe](https://nexsysla.com/co/centro-de-ayuda/condiciones-comerciales/marketplace/)
- [Nexsys — Cloud](https://nexsysla.com/co/cloud/)
- [Intel — Nexsys de Colombia](https://www.intel.com/content/www/us/en/partner/showcase/storefront/a5S3b0000004uUqEAI/nexsys-de-colombia.html)
- [Progress — REST services in OpenEdge](https://docs.progress.com/bundle/develop-openedge-webservices-122/page/REST-services-in-OpenEdge.html)

> Nota: la información pública no permite confirmar qué producto Progress usa Nexsys, ni el detalle de su arquitectura interna. Eso se pregunta y se valida en descubrimiento.
