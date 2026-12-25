# Módulo 3 — Análisis y arquitectura propuesta
## Decisiones, vistas C4, integración, IA con gobierno y macro-fases de construcción

> **Cómo usar este documento en entrevista.** Se distinguen tres capas y no se mezclan: (1) **hechos públicos** de Nexsys, con fuente; (2) **propuesta arquitectónica** de esta preparación, presentada como decisión con alternativas y trade-offs; (3) **supuestos por validar** en el descubrimiento. Nunca presentar la propuesta como experiencia vivida.

> **Actualización 24-dic-2026.** El alcance de producto no cambia: siguen los 24 módulos y las 4 macro-fases. Se alineó el detalle con el diseño vigente: estados y fallo de aprovisionamiento de `Subscription` (`PROVISIONING_FAILED`) y evento `ProvisioningFailed`; evento `ReconciliationMismatch`; evento de reserva `InventoryReserved`; SLO y RTO/RPO iguales a `05_robustez.md` §9; y la §10 se declara mapa de macro-fases, con el plan ejecutable (14 etapas, 51 paquetes de backend + 8 FE de portal, 10 gates, 192 sesiones) en `06_plan_implementacion_detallado.md`. El estado de construcción se actualizó al 24-dic.

> **Revisión de coherencia 24-dic-2026 (segunda pasada).** Se eliminaron las referencias a la ruta de 5 días y a los bloques `M2.x`: la §10.2–§10.6 hablan en etapas E1–E14 y paquetes WF. El ciclo de dependencias `billing` ↔ `subscriptions` se rompió (billing consume eventos; subscriptions no conoce a billing). El catálogo de tools quedó en 11 (`draft_quote` no persiste; `get_order_status`, `get_quote`, `search_knowledge` añadidas). El endpoint de pricing es `POST /api/v1/pricing/calculations`. Los criterios de IA y los SLO son los de `05` §7.5 y §9.1.

> **Fix pack de coherencia 24-dic-2026 (cuarta pasada, cierre de la auditoría de diseño).** `OrderDraftCreated` al crear el `DRAFT` y `OrderPlaced` en `submit`; `OrderConfirmed` lo produce Ordering y el ERP solo acusa o rechaza; `InvoiceIssued` lo produce Billing; `PaymentReceived`, Integration (ERP); E13 usa las 10 tools de lectura (9 de negocio + `search_knowledge`) y `draft_quote`. El plan ejecutable pasa a E4 antes de E2 (`06` §4).

---

## 1. Resumen ejecutivo

La propuesta no es "crear un marketplace desde cero". Es **evolucionar el marketplace de canal que Nexsys ya opera** hacia una plataforma B2B unificada que cubre los dos motores de ingreso —hardware transaccional y suscripción cloud— sobre un mismo modelo de socios, precios, disponibilidad y trazabilidad, **integrándose con ERP, CRM y portales de fabricantes en lugar de reemplazarlos**.

Forma técnica: **monolito modular Spring Boot 3 + PostgreSQL**, con **outbox transaccional → Kafka** para integración, **FastAPI** separado para el AI Sales Copilot y un **portal web** como cliente de la API. La construcción se ordena en **4 fases** —fundaciones comerciales, motor transaccional, ingresos recurrentes y cumplimiento, inteligencia y operación—; el detalle ejecutable de esas fases (14 etapas, 51 paquetes de backend + 8 FE de portal, 10 gates, 192 sesiones) está en `06_plan_implementacion_detallado.md`.

**Seis decisiones sostienen la propuesta**

1. **Monolito modular antes que microservicios:** las fronteras entre precio, cotización, orden, crédito e inventario todavía no son estables; se extraen servicios cuando exista una señal concreta.
2. **PostgreSQL es la fuente transaccional del marketplace:** el ERP sigue siendo dueño de contabilidad, cartera y factura fiscal; el CRM, del pipeline comercial.
3. **Outbox + Kafka con DLQ, reintentos e idempotencia:** un fallo en ERP, logística o un fabricante no puede perder una orden ni duplicar una reserva.
4. **El precio se calcula, no se guarda en la respuesta:** `PriceCalculation` con desglose de reglas, versión de lista, vigencia y moneda; el copiloto solo muestra lo que el Pricing Engine devolvió.
5. **La IA está subordinada al dominio:** el copiloto consulta tools autorizadas (catálogo, precio, ATP, crédito), cita fuentes y prepara borradores; jamás inventa precio, stock, crédito, estado ni fecha.
6. **La seguridad es estructural:** `tenant_id` más autorización por recurso (rol + atributo: territorio, segmento, autorización de fabricante) y auditoría append-only de toda decisión comercial.

**Lo que deliberadamente no se propone**

| No se propone | Por qué |
|---|---|
| Microservicios desde el día uno | Multiplica transacciones, pruebas y operación sin fronteras estables todavía. |
| Reemplazar ERP o CRM | Duplicar la fuente de verdad es el riesgo más caro de un marketplace corporativo. |
| Un LLM que calcule precios o stock | Un número inventado destruye la confianza del canal más rápido que un error de UI. |
| Kafka para cada paso interno | El outbox resuelve la consistencia; Kafka solo se usa donde hay consumidores externos reales. |
| Redis, MongoDB o DynamoDB por moda | Se incorporan únicamente con una necesidad medida (caché, idempotencia TTL, documentos). |
| Big-bang de migración | La convivencia con el marketplace actual se hace por capacidades y feature flags (strangler). |

**Cómo se sabrá que la arquitectura funciona (objetivos propuestos, a validar):** tiempo de cotización de horas a minutos; cero sobreasignación de stock o crédito; 100 % de cotizaciones con precio explicable (regla, versión, vigencia); cero pérdida de órdenes ante caída de ERP o logística; aislamiento multi-tenant demostrado con pruebas; trazabilidad completa de quién aprobó qué descuento.

---

## 2. Análisis del problema

### 2.1 Hechos públicos y su implicación arquitectónica

| Hecho observado (fuente pública) | Implicación para la arquitectura |
|---|---|
| Nexsys se presenta como **mayorista de valor agregado** con red de resellers, VARs, ISVs e integradores y relación declarada con más de 50 fabricantes (nexsysla.com/co/quienes-somos). | El cliente del sistema es el **partner**, no el consumidor final; el modelo debe soportar autorización por fabricante, territorio y segmento. |
| Ya opera un **marketplace de canal** (CSP Store / Marketplace) para suscripciones cloud: compra solo un reseller autorizado, con línea de crédito y facturación en USD (nexsysla.com, centro de ayuda Marketplace). | El punto de partida probable es **convivir y unificar**, no partir de cero; el diseño debe soportar suscripción, asientos y crédito desde el modelo base. |
| Reglas publicadas del marketplace Adobe: **una factura por cada orden de compra**, **cargos proporcionales por asientos adicionales**, ventana de cancelación, renovaciones automáticas y compromisos trienales (3YC). | Prorrateo, renovación, compromisos y facturación requieren **fechas efectivas, zona horaria y versión**, no cálculos con el reloj del servidor. |
| Restricciones de **territorio**, **segmento gobierno** y **certificaciones** del partner (mismas fuentes). | La autorización no es solo "rol": es **atributo** (territorio + segmento + certificación vigente + autorización del fabricante). |
| La operación de distribución y la dirección en **Cota, Cundinamarca** coinciden con `nexsysla.com/co` y el directorio de socios de Intel. | Contexto local: moneda COP además de USD, facturación electrónica y logística nacional a confirmar. |
| El uso de **Progress/OpenEdge** es una hipótesis de la preparación, no un hecho confirmado. | La integración con Progress se diseña como **puerto/adaptador**, se pregunta en descubrimiento y no se asume acceso directo a base de datos. |

### 2.2 Las cuatro tensiones que la arquitectura debe resolver

1. **Dos economías en un mismo sistema.** El hardware es una transacción con inventario, reserva y orden; la nube es un contrato con término, asientos, aprovisionamiento y renovación. Comparten actores y crédito, pero **no** el mismo ciclo de vida: forzar un solo modelo produce un `Order` lleno de campos opcionales y estados imposibles.
2. **El precio no es un atributo del producto.** Depende del partner, su contrato, su nivel, la vigencia, la moneda, el territorio y la autorización del fabricante. Guardar "el precio" en el catálogo es la causa típica de disputas comerciales y márgenes perdidos.
3. **La verdad está repartida.** El marketplace es dueño de la intención comercial y la coordinación (cotización, orden, compromiso, evento); el ERP es dueño de la contabilidad, la cartera y la factura fiscal; el CRM del pipeline; el fabricante del catálogo, el stock y los entitlements. La arquitectura debe **integrar sin duplicar**.
4. **El canal exige confianza.** Un reseller no puede ver precios, órdenes ni clientes de otro; un fabricante no puede ver información comercial de otro; toda decisión comercial debe poder reconstruirse (quién, cuándo, con qué regla y versión).

### 2.3 Lo que el software debe hacer imposible (invariantes rectoras)

1. Vender un producto de un fabricante **sin autorización vigente** para territorio y segmento.
2. Cotizar con un **precio sin fuente**: sin lista, regla, versión y vigencia.
3. **Sobreasignar** stock, cupo de crédito o asientos por concurrencia.
4. Aplicar una **transición de estado inválida** (confirmar una orden cancelada, renovar una suscripción terminada).
5. Otorgar un **descuento fuera de umbral** sin aprobación segregada (quien solicita no aprueba su propio descuento).
6. **Duplicar el efecto** de una orden, un pago o un webhook reintentado.
7. Que un **modelo de IA** produzca un precio, stock, crédito o estado que ningún sistema autorizado respaldó.
8. Que un tenant **lea o modifique** datos de otro por un `tenantId` enviado en el cuerpo.

### 2.4 Atributos de calidad priorizados (propuesta a validar)

| Atributo | Escenario | Objetivo propuesto | Trade-off aceptado |
|---|---|---|---|
| Exactitud comercial | Un reseller cotiza 50 portátiles con contrato vigente | Precio con desglose y vigencia en una sola llamada | Más latencia de cálculo que un precio cacheado sin contexto |
| Aislamiento multi-tenant | Partner A intenta leer una orden del partner B | Denegado y auditado, cubierto por prueba automatizada | Costo de pruebas de aislamiento en cada entrega |
| Resiliencia de integración | ERP no responde al confirmar una orden | La orden queda confirmada localmente y se reintenta; cero pérdida | Consistencia eventual con ERP (no inmediata) |
| Trazabilidad | Auditoría pregunta quién aprobó un descuento hace 6 meses | Reconstruible con regla, versión, actor y correlación | Almacenamiento adicional y disciplina de eventos |
| Rendimiento de catálogo | Búsqueda por atributos (16 GB, SSD 512) | Respuesta de lectura en cientos de ms (objetivo a medir) | Índices adicionales y cache si se justifica |
| Evolución | Pricing cambia cada semana | Liberar pricing sin recompilar todo el sistema | Disciplina de fronteras y pruebas de dependencias |
| Costo operativo | Un solo equipo pequeño | Un despliegue, una base, un pipeline | Escala vertical antes que horizontal en el core |
| Velocidad de entrega | Semana de preparación | Agregados con invariantes y pruebas por incremento | Menos amplitud por iteración, alcance por fases |

### 2.5 Supuestos que deben confirmarse en descubrimiento

| Supuesto | Por qué importa | Cómo se valida |
|---|---|---|
| Qué producto Progress/OpenEdge se usa y si existe API o solo base de datos | Define si la integración es por REST/SOAP, archivo o base de datos | Pregunta directa al dueño del sistema y al equipo de integración |
| Qué es "el marketplace" hoy: CSP Store, marketplace Adobe, catálogo de hardware o una plataforma nueva | Define el alcance y la estrategia de convivencia | Pregunta 1 del plan maestro + demo del sistema actual |
| Sistemas de registro para partner, producto, precio, inventario, orden, factura y suscripción | Evita duplicar verdades | Pregunta 3 + mapa de integraciones existente |
| Moneda y facturación por defecto (USD, COP, mixto) y facturación electrónica | Afecta billing, impuestos y redondeo | Pregunta 7 + revisión de condiciones comerciales |
| Volumetría (resellers activos, SKUs, órdenes/día, asientos) | Dimensiona caché, búsqueda y particionado | Pregunta 6 + analítica histórica |
| Nivel de autonomía esperado del copiloto (¿solo recomienda o también prepara cotizaciones?) | Define tools, human-in-the-loop y evaluación | Pregunta 6 + expectativa del cargo |

---

## 3. Vistas C4 de la arquitectura propuesta

### 3.1 Nivel 1 — Contexto

<figure class="arq-figure">
<svg viewBox="0 0 940 470" role="img" aria-label="Diagrama C4 de contexto: actores y sistemas externos que interactúan con el Marketplace B2B de Nexsys" xmlns="http://www.w3.org/2000/svg" font-family="Segoe UI, system-ui, sans-serif">
  <defs>
    <marker id="ctxArrow" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="7" markerHeight="7" orient="auto-start-reverse">
      <path d="M0 0 L10 5 L0 10 z" fill="var(--muted)"></path>
    </marker>
  </defs>
  <text x="20" y="26" font-size="13" font-weight="700" fill="var(--muted)">Nivel 1 · Contexto — quién usa y de qué depende el sistema</text>

  <rect x="20" y="48" width="200" height="74" rx="12" fill="var(--surface-2)" stroke="var(--line-strong)"></rect>
  <text x="34" y="76" font-size="13" font-weight="700" fill="var(--ink)">Proveedor de identidad</text>
  <text x="34" y="96" font-size="11.5" fill="var(--muted)">OAuth2 / OIDC corporativo</text>
  <text x="34" y="112" font-size="11.5" fill="var(--muted)">federado con resellers</text>

  <rect x="720" y="48" width="200" height="74" rx="12" fill="var(--surface-2)" stroke="var(--line-strong)"></rect>
  <text x="734" y="76" font-size="13" font-weight="700" fill="var(--ink)">Equipo comercial Nexsys</text>
  <text x="734" y="96" font-size="11.5" fill="var(--muted)">gerente de cuenta · pricing</text>
  <text x="734" y="112" font-size="11.5" fill="var(--muted)">aprobaciones · operación</text>

  <rect x="20" y="210" width="190" height="86" rx="12" fill="var(--surface-2)" stroke="var(--line-strong)"></rect>
  <text x="34" y="238" font-size="13" font-weight="700" fill="var(--ink)">Reseller / comprador</text>
  <text x="34" y="258" font-size="11.5" fill="var(--muted)">VAR · ISV · SI · integrador</text>
  <text x="34" y="274" font-size="11.5" fill="var(--muted)">persona autorizada del partner</text>

  <rect x="300" y="190" width="340" height="120" rx="14" fill="var(--accent)" stroke="var(--accent-2)" stroke-width="1.5"></rect>
  <text x="470" y="224" text-anchor="middle" font-size="16" font-weight="700" fill="var(--on-accent)">Marketplace B2B Nexsys</text>
  <text x="470" y="248" text-anchor="middle" font-size="12" fill="var(--on-accent)">catálogo · pricing · disponibilidad · cotización</text>
  <text x="470" y="268" text-anchor="middle" font-size="12" fill="var(--on-accent)">orden · suscripción · facturación · copiloto</text>
  <text x="470" y="292" text-anchor="middle" font-size="11" fill="var(--on-accent)">[Software en construcción — propuesta]</text>

  <rect x="20" y="372" width="200" height="76" rx="12" fill="var(--surface-2)" stroke="var(--line-strong)"></rect>
  <text x="34" y="400" font-size="13" font-weight="700" fill="var(--ink)">ERP / facturación</text>
  <text x="34" y="420" font-size="11.5" fill="var(--muted)">crédito, contabilidad, factura fiscal</text>
  <text x="34" y="436" font-size="11.5" fill="var(--muted)">Progress por confirmar</text>

  <rect x="250" y="372" width="190" height="76" rx="12" fill="var(--surface-2)" stroke="var(--line-strong)"></rect>
  <text x="264" y="400" font-size="13" font-weight="700" fill="var(--ink)">CRM</text>
  <text x="264" y="420" font-size="11.5" fill="var(--muted)">cuentas, oportunidades</text>
  <text x="264" y="436" font-size="11.5" fill="var(--muted)">renovaciones, actividades</text>

  <rect x="470" y="372" width="220" height="76" rx="12" fill="var(--surface-2)" stroke="var(--line-strong)"></rect>
  <text x="484" y="400" font-size="13" font-weight="700" fill="var(--ink)">Fabricantes</text>
  <text x="484" y="420" font-size="11.5" fill="var(--muted)">catálogo, stock, precios</text>
  <text x="484" y="436" font-size="11.5" fill="var(--muted)">entitlements y aprovisionamiento</text>

  <rect x="720" y="372" width="200" height="76" rx="12" fill="var(--surface-2)" stroke="var(--line-strong)"></rect>
  <text x="734" y="400" font-size="13" font-weight="700" fill="var(--ink)">Logística</text>
  <text x="734" y="420" font-size="11.5" fill="var(--muted)">tracking, seriales, POD</text>
  <text x="734" y="436" font-size="11.5" fill="var(--muted)">RMA y devoluciones</text>

  <line x1="210" y1="250" x2="298" y2="250" stroke="var(--muted)" stroke-width="1.6" marker-end="url(#ctxArrow)"></line>
  <text x="254" y="240" text-anchor="middle" font-size="10.5" fill="var(--muted)">HTTPS</text>

  <line x1="720" y1="86" x2="560" y2="188" stroke="var(--muted)" stroke-width="1.6" marker-end="url(#ctxArrow)"></line>
  <text x="650" y="128" text-anchor="middle" font-size="10.5" fill="var(--muted)">portal interno</text>

  <line x1="470" y1="190" x2="180" y2="122" stroke="var(--muted)" stroke-width="1.5" stroke-dasharray="5 4" marker-end="url(#ctxArrow)"></line>
  <text x="320" y="140" text-anchor="middle" font-size="10.5" fill="var(--muted)">OAuth2 / OIDC</text>

  <line x1="360" y1="310" x2="180" y2="370" stroke="var(--muted)" stroke-width="1.6" marker-end="url(#ctxArrow)"></line>
  <line x1="180" y1="376" x2="360" y2="312" stroke="var(--muted)" stroke-width="1.6" marker-end="url(#ctxArrow)"></line>
  <text x="250" y="344" text-anchor="middle" font-size="10.5" fill="var(--muted)">REST + eventos</text>

  <line x1="430" y1="310" x2="370" y2="370" stroke="var(--muted)" stroke-width="1.6" marker-end="url(#ctxArrow)"></line>
  <line x1="370" y1="376" x2="430" y2="312" stroke="var(--muted)" stroke-width="1.6" marker-end="url(#ctxArrow)"></line>
  <text x="412" y="350" text-anchor="middle" font-size="10.5" fill="var(--muted)">eventos / API</text>

  <line x1="520" y1="310" x2="560" y2="370" stroke="var(--muted)" stroke-width="1.6" marker-end="url(#ctxArrow)"></line>
  <line x1="560" y1="376" x2="520" y2="312" stroke="var(--muted)" stroke-width="1.6" marker-end="url(#ctxArrow)"></line>
  <text x="578" y="348" text-anchor="middle" font-size="10.5" fill="var(--muted)">API / portal</text>

  <line x1="600" y1="310" x2="790" y2="370" stroke="var(--muted)" stroke-width="1.6" marker-end="url(#ctxArrow)"></line>
  <line x1="790" y1="376" x2="600" y2="312" stroke="var(--muted)" stroke-width="1.6" marker-end="url(#ctxArrow)"></line>
  <text x="742" y="346" text-anchor="middle" font-size="10.5" fill="var(--muted)">webhooks / archivos</text>
</svg>
<figcaption class="chain-caption">El marketplace coordina; no sustituye al ERP (contabilidad, cartera, factura fiscal), al CRM (pipeline) ni a los portales de fabricante (catálogo, stock, entitlements).</figcaption>
</figure>

### 3.2 Nivel 2 — Contenedores

<figure class="arq-figure">
<svg viewBox="0 0 940 596" role="img" aria-label="Diagrama C4 de contenedores: portal web, marketplace-core, ai-copilot, PostgreSQL, Kafka, almacenamiento de objetos y sistemas externos" xmlns="http://www.w3.org/2000/svg" font-family="Segoe UI, system-ui, sans-serif">
  <defs>
    <marker id="boxArrow" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="7" markerHeight="7" orient="auto-start-reverse">
      <path d="M0 0 L10 5 L0 10 z" fill="var(--muted)"></path>
    </marker>
  </defs>
  <text x="20" y="26" font-size="13" font-weight="700" fill="var(--muted)">Nivel 2 · Contenedores — un despliegue para el núcleo, servicios satélite donde hay razón</text>

  <rect x="20" y="150" width="170" height="86" rx="12" fill="var(--surface-2)" stroke="var(--line-strong)"></rect>
  <text x="34" y="178" font-size="13" font-weight="700" fill="var(--ink)">Portal web</text>
  <text x="34" y="198" font-size="11.5" fill="var(--muted)">SPA React / Next.js</text>
  <text x="34" y="214" font-size="11.5" fill="var(--muted)">reseller · interno · admin</text>

  <rect x="232" y="52" width="410" height="220" rx="14" fill="var(--accent)" stroke="var(--accent-2)" stroke-width="1.5"></rect>
  <text x="437" y="80" text-anchor="middle" font-size="15" font-weight="700" fill="var(--on-accent)">marketplace-core · Spring Boot 3 (Java 17)</text>
  <text x="437" y="100" text-anchor="middle" font-size="11.5" fill="var(--on-accent)">monolito modular — API REST /api/v1 + consumidor outbox</text>

  <rect x="250" y="116" width="118" height="34" rx="8" fill="var(--accent-soft)" stroke="var(--accent)"></rect>
  <text x="309" y="137" text-anchor="middle" font-size="11" fill="var(--ink)">platform</text>
  <rect x="378" y="116" width="118" height="34" rx="8" fill="var(--accent-soft)" stroke="var(--accent)"></rect>
  <text x="437" y="137" text-anchor="middle" font-size="11" fill="var(--ink)">network</text>
  <rect x="506" y="116" width="118" height="34" rx="8" fill="var(--accent-soft)" stroke="var(--accent)"></rect>
  <text x="565" y="137" text-anchor="middle" font-size="11" fill="var(--ink)">catalog</text>

  <rect x="250" y="158" width="118" height="34" rx="8" fill="var(--accent-soft)" stroke="var(--accent)"></rect>
  <text x="309" y="179" text-anchor="middle" font-size="11" fill="var(--ink)">pricing</text>
  <rect x="378" y="158" width="118" height="34" rx="8" fill="var(--accent-soft)" stroke="var(--accent)"></rect>
  <text x="437" y="179" text-anchor="middle" font-size="11" fill="var(--ink)">inventory</text>
  <rect x="506" y="158" width="118" height="34" rx="8" fill="var(--accent-soft)" stroke="var(--accent)"></rect>
  <text x="565" y="179" text-anchor="middle" font-size="11" fill="var(--ink)">sales</text>

  <rect x="250" y="200" width="118" height="34" rx="8" fill="var(--accent-soft)" stroke="var(--accent)"></rect>
  <text x="309" y="221" text-anchor="middle" font-size="11" fill="var(--ink)">ordering</text>
  <rect x="378" y="200" width="118" height="34" rx="8" fill="var(--accent-soft)" stroke="var(--accent)"></rect>
  <text x="437" y="221" text-anchor="middle" font-size="11" fill="var(--ink)">billing</text>
  <rect x="506" y="200" width="118" height="34" rx="8" fill="var(--accent-soft)" stroke="var(--accent)"></rect>
  <text x="565" y="221" text-anchor="middle" font-size="11" fill="var(--ink)">subscriptions</text>

  <text x="437" y="256" text-anchor="middle" font-size="10.5" fill="var(--on-accent)">shared kernel: Money · DomainException · OutboxEvent · AuditEvent · ProblemDetail</text>

  <rect x="712" y="52" width="208" height="96" rx="12" fill="var(--surface-2)" stroke="var(--line-strong)"></rect>
  <text x="726" y="80" font-size="13" font-weight="700" fill="var(--ink)">ai-copilot · FastAPI</text>
  <text x="726" y="100" font-size="11.5" fill="var(--muted)">tools REST + RAG (pgvector)</text>
  <text x="726" y="116" font-size="11.5" fill="var(--muted)">evals · HITL · sin escritura</text>
  <text x="726" y="132" font-size="11.5" fill="var(--muted)">directa en dominio</text>

  <rect x="232" y="336" width="230" height="86" rx="12" fill="var(--surface-2)" stroke="var(--line-strong)"></rect>
  <text x="246" y="364" font-size="13" font-weight="700" fill="var(--ink)">PostgreSQL</text>
  <text x="246" y="384" font-size="11.5" fill="var(--muted)">fuente transaccional · Flyway</text>
  <text x="246" y="400" font-size="11.5" fill="var(--muted)">outbox · auditoría · pgvector</text>

  <rect x="492" y="336" width="176" height="86" rx="12" fill="var(--surface-2)" stroke="var(--line-strong)"></rect>
  <text x="506" y="364" font-size="13" font-weight="700" fill="var(--ink)">Kafka</text>
  <text x="506" y="384" font-size="11.5" fill="var(--muted)">eventos versionados</text>
  <text x="506" y="400" font-size="11.5" fill="var(--muted)">DLQ · reintentos</text>

  <rect x="698" y="336" width="222" height="86" rx="12" fill="var(--surface-2)" stroke="var(--line-strong)"></rect>
  <text x="712" y="364" font-size="13" font-weight="700" fill="var(--ink)">Almacenamiento de objetos</text>
  <text x="712" y="384" font-size="11.5" fill="var(--muted)">fichas, manuales, PDF, adjuntos</text>
  <text x="712" y="400" font-size="11.5" fill="var(--muted)">metadata en PostgreSQL</text>

  <rect x="20" y="474" width="176" height="66" rx="12" fill="var(--surface-2)" stroke="var(--line-strong)"></rect>
  <text x="34" y="500" font-size="12.5" font-weight="700" fill="var(--ink)">ERP / facturación</text>
  <text x="34" y="520" font-size="11" fill="var(--muted)">crédito · factura fiscal</text>

  <rect x="212" y="474" width="150" height="66" rx="12" fill="var(--surface-2)" stroke="var(--line-strong)"></rect>
  <text x="226" y="500" font-size="12.5" font-weight="700" fill="var(--ink)">CRM</text>
  <text x="226" y="520" font-size="11" fill="var(--muted)">pipeline · renovaciones</text>

  <rect x="378" y="474" width="178" height="66" rx="12" fill="var(--surface-2)" stroke="var(--line-strong)"></rect>
  <text x="392" y="500" font-size="12.5" font-weight="700" fill="var(--ink)">Fabricantes</text>
  <text x="392" y="520" font-size="11" fill="var(--muted)">API / portal / EDI</text>

  <rect x="572" y="474" width="160" height="66" rx="12" fill="var(--surface-2)" stroke="var(--line-strong)"></rect>
  <text x="586" y="500" font-size="12.5" font-weight="700" fill="var(--ink)">Logística</text>
  <text x="586" y="520" font-size="11" fill="var(--muted)">tracking · POD · RMA</text>

  <rect x="748" y="474" width="172" height="66" rx="12" fill="var(--surface-2)" stroke="var(--line-strong)"></rect>
  <text x="762" y="500" font-size="12.5" font-weight="700" fill="var(--ink)">Observabilidad</text>
  <text x="762" y="520" font-size="11" fill="var(--muted)">OTel · métricas · trazas</text>

  <line x1="190" y1="193" x2="230" y2="193" stroke="var(--muted)" stroke-width="1.6" marker-end="url(#boxArrow)"></line>
  <text x="210" y="183" text-anchor="middle" font-size="10" fill="var(--muted)">REST</text>

  <line x1="437" y1="272" x2="437" y2="334" stroke="var(--muted)" stroke-width="1.6" marker-end="url(#boxArrow)"></line>
  <line x1="380" y1="336" x2="380" y2="274" stroke="var(--muted)" stroke-width="1.6" marker-end="url(#boxArrow)"></line>
  <text x="398" y="310" font-size="10.5" fill="var(--muted)">JDBC — misma transacción para agregado + outbox</text>

  <line x1="642" y1="240" x2="700" y2="240" stroke="var(--muted)" stroke-width="1.6" marker-end="url(#boxArrow)"></line>
  <line x1="700" y1="200" x2="644" y2="200" stroke="var(--muted)" stroke-width="1.6" marker-end="url(#boxArrow)"></line>
  <text x="672" y="232" text-anchor="middle" font-size="10" fill="var(--muted)">tools /api/v1</text>

  <line x1="640" y1="262" x2="560" y2="336" stroke="var(--muted)" stroke-width="1.6" marker-end="url(#boxArrow)"></line>
  <text x="612" y="304" font-size="10.5" fill="var(--muted)">outbox → publish</text>

  <line x1="580" y1="378" x2="700" y2="472" stroke="var(--muted)" stroke-width="1.5" stroke-dasharray="5 4" marker-end="url(#boxArrow)"></line>
  <line x1="520" y1="422" x2="384" y2="472" stroke="var(--muted)" stroke-width="1.5" stroke-dasharray="5 4" marker-end="url(#boxArrow)"></line>
  <line x1="300" y1="422" x2="130" y2="472" stroke="var(--muted)" stroke-width="1.5" stroke-dasharray="5 4" marker-end="url(#boxArrow)"></line>
  <text x="104" y="404" font-size="10.5" fill="var(--muted)">eventos + REST</text>

  <line x1="642" y1="378" x2="752" y2="472" stroke="var(--muted)" stroke-width="1.5" stroke-dasharray="5 4" marker-end="url(#boxArrow)"></line>
  <text x="806" y="446" font-size="10.5" fill="var(--muted)">OTel / Micrometer</text>

  <text x="20" y="580" font-size="10.5" fill="var(--muted)">Redis: solo si hay evidencia de cuello de botella (caché de catálogo/precio con TTL corto e invalidación por evento). No aparece en el camino crítico.</text>
</svg>
<figcaption class="chain-caption">El núcleo es un único despliegue Spring Boot con módulos internos; el copiloto nace separado por lenguaje y cadencia; Kafka solo transporta integración con sistemas externos. El diagrama muestra los módulos comerciales principales; `logistics`, `integration`, `audit` e `identity` (dentro de `platform`) se omiten por claridad.</figcaption>

**Portal web (frontend).** El contenedor «Portal web» es una aplicación Next.js + TypeScript que consume `/api/v1` a través de un BFF-lite con cookie `httpOnly` (OIDC PKCE), sin lógica de negocio en el cliente; su primer corte es el portal del reseller (login, catálogo, precio explicable, carrito, cotización, orden y factura), con 8 paquetes FE, 32 sesiones y gate G9. Diseño completo en `11_frontend_portal.md`; decisión en ADR-13.
</figure>

### 3.3 Nivel 3 — Componentes internos del núcleo

| Contexto (paquete) | Responsabilidad | Depende de | Regla de dependencia |
|---|---|---|---|
| `tenancy`, `identity`, `audit` (en el código actual, `tenancy`; antes llamados en conjunto `platform`) | Tenant, usuarios, roles, política de acceso, auditoría append-only | shared | Es la base; nadie la importa hacia arriba salvo `api` a través de interfaces |
| `network` (partners, manufacturers, suppliers, contracts) | Autorizaciones de fabricante, certificaciones, contratos, compromisos, reglas comerciales | shared, catalog (IDs) | No conoce precios calculados; expone reglas |
| `catalog` (product, sku, categories) | Catálogo, atributos normalizados, SKU, bundles, publicación | shared | No conoce órdenes |
| `pricing` (price lists, discount policies, price calculation) | Precio contextual explicable, descuentos, aprobaciones, vigencia y moneda | network (contratos), catalog (SKU), shared | Servicio de dominio puro; sin acceso a HTTP |
| `inventory` (nodes, stock items, reservations, availability) | Stock por nodo, reservas con expiración, ATP con timestamp | catalog, shared | No conoce cotizaciones |
| `sales` (cart, quote, quote versions, approvals) | Intención de compra, versiones inmutables, vigencia, conversión a orden | pricing, inventory, network | Orquesta; no calcula precio por sí mismo |
| `ordering` (sales order, purchase order, fulfillment state) | Estado de la orden, coordinación de reserva, crédito y despacho | sales, inventory, network (puertos); `credit` como puerto local | Publica hechos; no llama a ERP ni a billing en línea |
| `billing` | Factura del marketplace, notas crédito, prorrateo de asientos, conciliación | ordering (eventos), subscriptions (eventos: `SubscriptionActivated`, `SeatChanged`) | La factura fiscal vive en ERP; aquí el documento comercial. Consume hechos; `subscriptions` no lo llama |
| `subscriptions` | Término, asientos, entitlement, renovaciones, compromisos | catalog, network, integration (puerto de aprovisionamiento) | Máquinas de estado explícitas. No conoce `billing`: publica hechos y `billing` reacciona (rompe el ciclo) |
| `logistics` | Despacho, tracking, seriales, POD, RMA | ordering | Consume y publica eventos |
| `integration` | Adaptadores ERP/CRM/fabricantes, outbox publisher, DLQ, replay, reconciliación | shared, eventos de todos | Único lugar con clientes externos |
| `shared` (kernel) | `Money`, `DomainException`, `OutboxEvent`, `AuditEvent`, `ProblemDetail`, IDs | — | Sin lógica de negocio; vetado de crecer |
| `api` (capa, no contexto: cada contexto tiene su `api`) | Controladores REST `/api/v1`, DTOs, mapeo a ProblemDetail, OpenAPI | application services | Fino: no contiene reglas. La lista canónica de contextos y paquetes es la de `06` §3.6 |

**Cómo se hace cumplir la modularidad:** pruebas de arquitectura (ArchUnit) que prohíben imports entre contextos no permitidos; cada contexto con su propio esquema de migraciones Flyway dentro de la misma base (`V1__core_schema.sql` existente; `V2`–`V18` definidas paquete a paquete en `06_plan_implementacion_detallado.md`); eventos internos explícitos; revisión de que `shared` no se convierta en un cajón de sastre.

### 3.4 Vista de despliegue y entornos

| Entorno | Qué corre | Datos | Uso |
|---|---|---|---|
| Local / dev | `docker compose`: PostgreSQL 16, Kafka (KRaft), marketplace-core, ai-copilot, portal | Semilla sintética | Desarrollo y demo con un comando |
| Test / CI | H2 para pruebas de contexto (como hoy) y Testcontainers PostgreSQL para integración de repositorios y outbox | Efímero | Pipeline en cada push |
| Staging | Kubernetes (1 réplica por servicio), PostgreSQL gestionado, Kafka gestionado | Anonimizado o sintético | Validación previa, pruebas de carga |
| Producción | Kubernetes multi-AZ: 2+ réplicas de `marketplace-core`, HPA por CPU/latencia; PostgreSQL con réplica de lectura y PITR; Kafka con 3 brokers; object storage | Reales | Operación |

---

## 4. Decisiones de arquitectura (ADR)

| ID | Decisión | Alternativa descartada | Motivo | Consecuencia | Señal para revisar |
|---|---|---|---|---|---|
| ADR-01 | **Monolito modular** Spring Boot con paquetes por contexto | Microservicios por dominio | Fronteras aún inestables; invariantes fuertes entre precio, cotización, orden, crédito y stock; un equipo pequeño | Un despliegue y una transacción local; acoplamiento controlado por ArchUnit | Escalamiento desigual, equipos autónomos, ciclos de release distintos |
| ADR-02 | **PostgreSQL** fuente transaccional; ERP dueño de contabilidad/cartera/factura fiscal, CRM del pipeline | Base compartida con ERP o marketplace como fuente de verdad contable | Evitar doble verdad; el marketplace debe poder operar aunque el ERP se caiga | Consistencia eventual con ERP; reconciliación obligatoria | Requisito regulatorio de facturación dentro del marketplace |
| ADR-03 | **Outbox transaccional + Kafka** con DLQ y reintentos | Publicar a Kafka dentro del caso de uso; o polling al ERP | Atomicidad entre cambio de estado y evento; reintentos sin perder eventos | Complejidad del publicador y del monitoreo de lag/DLQ | Si no hay consumidores externos reales, basta outbox sin Kafka |
| ADR-04 | **Idempotencia** por `Idempotency-Key` en comandos críticos + dedupe por `eventId` en consumidores | Confiar en "exactly once" | Entrega al menos una vez es la realidad de Kafka y de los webhooks | Tabla de idempotencia con TTL/limpieza; pruebas de reenvío | Crecimiento de la tabla; requisitos de retención |
| ADR-05 | **Multi-tenant** con `tenant_id` + autorización por recurso y atributo; pruebas de aislamiento | `WHERE tenant_id = ?` en cada consulta | Una fuga entre resellers es un incidente reputacional y contractual | Middleware/filtro de tenant, pruebas negativas obligatorias | Si se adopta schema-per-tenant por exigencia de un cliente |
| ADR-06 | **Bloqueo optimista** (`version`) + reservas con expiración | Bloqueo pesimista generalizado | Evitar contención en lecturas concurrentes de catálogo y carrito | Reintentos controlados en conflictos de reserva/cupo | Contención alta medida en reservas → considerar bloqueo pesimista acotado |
| ADR-07 | **Pricing Engine** con `PriceCalculation` explicable (reglas, versión, vigencia, moneda) y `Money(BigDecimal)` | Precio materializado en catálogo; `double` | Auditabilidad y defensa comercial del precio; evitar errores de redondeo | Cálculo más costoso; caché por (partner, sku, cantidad, fecha) si se mide | Si el costo de cálculo supera el presupuesto de latencia |
| ADR-08 | **Copiloto FastAPI separado**, tool calling obligatorio, RAG con pgvector, evals y HITL | Copiloto dentro del monolito; LLM con acceso SQL directo | Otro lenguaje, otro ciclo de vida, otro perfil de escalamiento; la IA no debe escribir en el dominio | Servicio adicional que operar; contrato de tools versionado | Si el copiloto se simplifica a un asistente de UI sin herramientas |
| ADR-09 | **API-first** OpenAPI 3.1, RFC 9457 (`ProblemDetail`), versionado `/api/v1`, `Idempotency-Key`, `ETag` | Contratos informales | Integración con ERP/CRM y portal sin ambigüedad; pruebas de contrato | Disciplina de documentación y compatibilidad | Cambios incompatibles → nueva versión de API |
| ADR-10 | **Eventos de dominio versionados** con sobre (`eventId`, `type`, `version`, `occurredAt`, `tenantId`, `correlationId`, `causationId`, `payload`) | Publicar entidades completas | Evolución sin romper consumidores; trazabilidad causal | Gobierno de esquemas y compatibilidad hacia atrás | Consumidores que exigen el estado completo → proyecciones |
| ADR-11 | **Redis solo con evidencia**; caché de catálogo/precio con TTL corto e invalidación por evento | Caché desde el día uno | Evitar una fuente de inconsistencia de precios | Si aparece, requiere invalidación explícita y observabilidad | p95 de lectura fuera de objetivo con causa medida en BD |
| ADR-12 | **Auditoría append-only** y correlación por `correlationId` en API, eventos y logs | Logs de aplicación como auditoría | Evidencia reconstruible para disputas y auditoría interna | Volumen y retención definidos; exportación a SIEM | Exigencia de retención regulatoria específica |
| ADR-13 | **Portal web Next.js/TypeScript con BFF-lite**: OIDC PKCE, cookie `httpOnly`, tipos desde OpenAPI, sin lógica de negocio en el cliente | SPA sin BFF con token en `localStorage`; o añadir lógica de precio en la UI | El navegador no ve el JWT, no hay CORS y el contrato manda sobre la UI; P-13 y ADR-09 se mantienen | 8 paquetes FE, 32 S y gate G9 (`11_frontend_portal.md`); exige CI de frontend y pruebas E2E | Equipo sin capacidad de frontend o cambio de framework |

---

## 5. Integración y flujos críticos

### 5.1 Flujo hardware — 50 portátiles (orden idempotente)

| # | Paso | Actor / sistema | Regla que debe cumplirse |
|---|---|---|---|
| 1 | Buscar "portátil empresarial 16 GB / SSD 512 GB" | Reseller → Marketplace | Solo aparecen productos autorizados para el partner (fabricante, territorio, segmento) |
| 2 | Consultar precio y disponibilidad | Marketplace → Pricing / Inventory | Precio con desglose, versión y vigencia; ATP con timestamp y fuente |
| 3 | Solicitar cotización por 50 unidades | Reseller → Sales | Se crea `Quote` + `QuoteVersion` inmutable con vigencia |
| 4 | Aplicar descuento si excede umbral | Pricing | `DiscountRequested` → aprobación segregada (`DiscountApproved`) |
| 5 | Emitir orden de compra | Reseller → Ordering | Requiere `Idempotency-Key`; valida crédito y contrato vigente; crea la orden y la pasa a `PENDING_VALIDATION` con `OrderPlaced` + `OutboxEvent` en la misma transacción |
| 6 | Reservar disponibilidad | Inventory | `InventoryReserved` con expiración; `UPDATE` condicional sobre ATP; concurrencia por `version` |
| 7 | Confirmar orden | Ordering | Transición válida; escribe `OrderConfirmed` + `OutboxEvent` en la misma transacción |
| 8 | Publicar evento | Outbox publisher → Kafka | Al menos una vez; reintentos con backoff; DLQ si falla |
| 9 | Crear orden de venta / validar cartera | ERP | Consumidor idempotente por `eventId`; respuesta asíncrona: acuse o rechazo (`OrderConfirmed` lo produce Ordering, no el ERP) |
| 10 | Orden de compra al fabricante / drop-ship | ERP / Marketplace → Fabricante | Referencia externa guardada; reconciliación si no responde |
| 11 | Despacho y logística | Logística | `ShipmentDispatched` → `ShipmentDelivered`; seriales y POD |
| 12 | Facturar | ERP (factura fiscal) + Billing (documento comercial) | Una factura por orden de compra enviada (regla publicada del marketplace de canal) |
| 13 | Cerrar | Ordering / CRM | `InvoiceIssued`; estado final visible para el reseller |

**Si falla el paso 9 o el 11:** la orden es válida en el marketplace; el evento queda en outbox/Kafka con reintentos, DLQ y una cola de reconciliación. La regla es **cero pérdida de orden** antes que consistencia inmediata.

### 5.2 Flujo cloud — 100 asientos (suscripción y renovación)

| # | Paso | Actor / sistema | Regla que debe cumplirse |
|---|---|---|---|
| 1 | Ordenar 100 asientos, término 12 meses | Reseller → Subscriptions | Contrato, moneda y línea de crédito vigentes |
| 2 | Validar crédito y condiciones | Credit / Billing | Cupo y plazo del partner; rechazo explícito si excede |
| 3 | Crear suscripción y entitlements | Subscriptions | Máquina de estados: `DRAFT → PROVISIONING → ACTIVE → PAST_DUE → SUSPENDED → CANCELLED / EXPIRED`, con alterno `PROVISIONING_FAILED`; activar exige entitlement y asientos iguales a los vendidos |
| 4 | Aprovisionar licencias | Subscriptions → Portal / API del fabricante | Llamada idempotente al fabricante; se reintenta hasta 5 veces con backoff. Al agotar los intentos: `PROVISIONING_FAILED`, evento `ProvisioningFailed` y **sin factura**. `Entitlement ID` se guarda como referencia externa |
| 5 | Confirmar acceso | Marketplace → Reseller | Estado y fecha de renovación visibles |
| 6 | Facturar | Billing / ERP | Mensual o anual según contrato; moneda de la suscripción; no se factura hasta `ACTIVE` |
| 7 | Altas, bajas y cambios de asiento | Reseller → Subscriptions | `SeatChanged` con prorrateo calculado con fecha efectiva y zona horaria del contrato |
| 8 | Renovación | Subscriptions | `RenewalDue` con antelación; auto-renovación si el contrato lo permite; `RenewalCompleted`; una sola vez por periodo |
| 9 | Reconciliar consumo y entitlement | Portal fabricante → Subscriptions / Billing | Toda diferencia emite `ReconciliationMismatch` con evidencia `{type, entityRef, expected, actual}` y abre un caso; genera ajuste o nota crédito, nunca edición silenciosa de la factura |

### 5.3 Contrato de eventos (extracto del catálogo de `02_modelo_dominio_completo.md` §8)

| Evento | Productor | Consumidores | Clave de partición | Regla de idempotencia |
|---|---|---|---|---|
| `PartnerOnboarded` | Network | Pricing, Credit, CRM, Audit | `partnerId` | `eventId` único; proyección upsert por `partnerId` |
| `PriceListPublished` | Pricing | Quote, Cart, AI Copilot | `priceListId` | Vigencia por versión; nunca sobrescribir historial |
| `PriceCalculated` | Pricing | Quote, AI Copilot | `partnerId` | Solo lectura/explicación; no es un hecho financiero |
| `QuoteVersioned` | Sales | CRM, Notification | `quoteId` | Versiones inmutables monotónicas |
| `OrderPlaced` | Ordering | ERP, CRM, Inventory, Billing, Audit | `orderId` | `eventId` + `orderId` en tabla de deduplicación |
| `OrderConfirmed` | Ordering | Inventory, Fulfillment, Billing | `orderId` | Transición idempotente por estado esperado |
| `InventoryReserved` | Inventory | Ordering | `skuId` + nodo | Reserva con `transactionId` único |
| `InvoiceIssued` | Billing | Ordering, CRM, Audit | `orderId` | Número de factura único por orden; la factura fiscal la emite el ERP con `externalRef` |
| `SubscriptionActivated` | Subscriptions | Billing, CRM, Entitlement, Audit | `subscriptionId` | Alta única por contrato |
| `SeatChanged` | Subscriptions | Billing, Manufacturer integration | `subscriptionId` | Delta firmado con `changeId` |
| `RenewalDue` | Subscriptions | CRM, Sales, Notification | `subscriptionId` | Un aviso por periodo y umbral |
| `ProvisioningFailed` | Subscriptions | Billing, Operations, CRM, Audit | `subscriptionId` | Un evento por suscripción tras agotar los 5 intentos; no se factura; alerta `ProvisioningFailed` en operación |
| `ReconciliationMismatch` | Integration | Operations, Audit | `entityRef` | Alerta abierta única por `(type, entityRef)`; la resolución se registra con actor y motivo; abierta > 24 h es incidente |
| `ShipmentDispatched` | Logistics | Ordering, CRM, Notification | `orderId` | Tracking único |
| `IntegrationSyncFailed` | Integration | Operations, DLQ, Audit | `endpointId` | Reintento manual desde DLQ con el mismo `eventId` |
| `AiRecommendationGenerated` | AI Copilot | Audit, Analytics | `conversationId` | No modifica transacciones; solo evidencia |

**Reglas del sobre de evento:** `eventId` (UUID), `type`, `version` (entero, semver del esquema), `occurredAt` (ISO-8601 con zona), `tenantId`, `correlationId`, `causationId`, `payload`. Compatibilidad hacia atrás: solo campos opcionales nuevos; cambios de significado exigen nueva versión de tipo.

### 5.4 Manejo de fallos y reconciliación

1. **Reintentos** con backoff exponencial y jitter; máximo de intentos por consumidor; luego **DLQ** con evidencia (payload, error, traza).
2. **Replay** manual desde `POST /api/v1/integrations/outbox/{id}/replay` y `POST /integrations/dlq/{id}/replay`, auditado.
3. **Reconciliación programada** por dominio: órdenes sin `OrderConfirmed` en > N minutos, suscripciones sin entitlement, reservas expiradas sin liberar, facturas sin orden, stock contra movimientos y cartera contra el ERP.
4. **Orden por agregado:** el relay reclama en orden y no publica un evento si hay otro anterior del mismo `aggregateId` en `PENDING`/`PUBLISHING`/`FAILED`; la partición es `tenantId:aggregateId`. Si un evento llega fuera de orden, el consumidor de proyección compara `aggregateVersion` y descarta el obsoleto; los consumidores de hechos aplican por `eventId` (inbox).
5. **Circuit breaker y timeouts** en adaptadores externos; nunca una llamada síncrona bloquea la confirmación local de una orden.
6. **Exactly-once no se promete**: se garantiza *at-least-once* + idempotencia en el consumidor.
7. **Evidencia uniforme de discrepancias:** toda diferencia detectada por reconciliación programada o por webhook emite `ReconciliationMismatch` con `{type, entityRef, expected, actual}`, queda en auditoría y abre un caso en Operations; abierta más de 24 h es incidente operativo.

Los contratos verificables que derivan de aquí —las 17 propiedades P-01…P-17, cada una con su mecanismo y su prueba: outbox en la misma transacción, reserva condicional con `UPDATE` y `CHECK`, redondeo y prorrateo, compensaciones, outbox reclamable con `SKIP LOCKED`, aislamiento por RLS y runbooks de operación— están en `05_robustez.md`; los gates de CI que las ejecutan, en `05` §10.

---

## 6. Seguridad, multi-tenancy y auditoría

| Amenaza / riesgo | Control propuesto |
|---|---|
| Fuga entre tenants (reseller A ve datos de B) | `tenant_id` derivado del token (nunca del body), política de acceso por recurso, pruebas negativas en CI, revisión de consultas nativas |
| Escalada de privilegios (rol de admin, permisos de otro tenant) | RBAC + atributo (territorio, segmento, fabricante autorizado, certificación vigente); separación de la administración de identidad |
| Uso indebido de credenciales de API | OAuth2 client credentials con scopes mínimos, rotación, hash del secreto, rate limiting, bloqueo por intentos |
| Aprobar el propio descuento | Segregación de funciones: `DiscountRequested` y `DiscountApproved` con actores distintos y umbral por rol |
| Manipulación de precio en tránsito | El precio se recalcula en el servidor en cada paso (cotización → orden); nunca se confía en el total enviado por el cliente |
| Acceso indebido a documentos (facturas, contratos) | URLs firmadas con expiración, verificación de tenant y rol antes de firmar |
| Repudio de acciones | Auditoría append-only con actor, tenant, recurso, antes/después, `correlationId` y exportación a SIEM |
| Inyección / dependencias vulnerables | Validación en el borde, parámetros preparados, SAST + escaneo de dependencias en CI, imagen mínima |

**Principios:** mínimo privilegio, defensa en profundidad, secretos en un gestor (no en variables ni repositorio), cifrado en tránsito (TLS 1.2+) y en reposo, y un modelo de amenazas revisado en Fase 4. Los requisitos regulatorios locales (facturación electrónica, protección de datos) se **confirman con el equipo legal de Nexsys** y se tratan como integraciones, no como suposiciones.

---

## 7. IA: copiloto con gobierno

### 7.1 Principio rector

> La IA **propone y explica**; el dominio **decide**. Ningún número de precio, stock, crédito, descuento, estado o fecha nace de un LLM: todos vienen de una tool que devuelve datos del sistema autorizado, con su fuente y su timestamp.

### 7.2 Tools del copiloto (superficie mínima)

| Tool | Qué hace | Devuelve | Límite |
|---|---|---|---|
| `search_catalog` | Búsqueda por atributos y categoría | Productos/SKU autorizados para el partner | Solo lectura; filtrada por tenant y autorización de fabricante |
| `get_partner_price` | Invoca `POST /api/v1/pricing/calculations` | Precio con desglose, versión, vigencia, moneda | No acepta precios del prompt; calcula siempre en el servidor |
| `check_availability` | Consulta ATP del SKU | Cantidad, lead time, nodo, timestamp | Sin compromiso de reserva |
| `get_credit_status` | Consulta cupo y estado de cartera (ERP) | Límite, usado, disponible, estado | Solo lectura; dato financiero sensible con scope específico |
| `get_contract_terms` | Condiciones vigentes del partner | Términos, compromisos, moneda | Solo lectura |
| `draft_quote` | Prepara un borrador de cotización | `DraftQuote` en memoria: líneas, `priceCalculationId`, `validUntil`, avisos | **No persiste**; crear el `Quote` en `DRAFT` exige confirmación humana (`POST /quotes/drafts` con `X-Confirm-Draft`, WF-46) |
| `get_subscription_status` | Estado de suscripción y renovación | Término, asientos, próxima renovación | Solo lectura |
| `list_authorized_manufacturers` | Autorizaciones vigentes | Fabricantes, territorio, segmento | Solo lectura |
| `get_order_status` | Estado, líneas y entregas de una orden | Estado, hitos, tracking | Solo lectura; filtrado por partner del token |
| `get_quote` | Versión vigente de una cotización | Líneas, totales, vigencia, estado | Solo lectura |
| `search_knowledge` | Búsqueda semántica en fichas, manuales y políticas (RAG) | Fragmentos con cita (`documentId`, `page`, `version`) | Solo lectura; documento vencido no se cita (WF-45) |

> Catálogo canónico de 11 tools. Los paquetes que las implementan: WF-44 (las 9 de lectura del marketplace), WF-45 (`search_knowledge`), WF-46 (`draft_quote`). El servidor MCP que las expone se diseña en `08_ai_copilot_y_mcp.md`.

### 7.3 RAG y evaluación

- **Fuentes RAG:** fichas de producto, manuales, políticas comerciales, condiciones de fabricante, preguntas frecuentes. Vectorización en **pgvector** dentro de PostgreSQL; metadatos por tenant/fabricante para filtrar antes de recuperar.
- **Respuesta con citas:** cada afirmación documental incluye la fuente; si no hay fuente, el copiloto lo dice y dirige a un humano.
- **Set de evaluación** (golden set) construido con casos reales: consulta de catálogo, precio, disponibilidad, crédito, comparación de alternativas, borrador de cotización. Métricas: precisión de tool calls, acierto de datos (precio/stock exacto), groundedness de citas, tasa de escalamiento a humano, latencia y costo por conversación.
- **Human-in-the-loop obligatorio:** enviar una cotización, aprobar un descuento o crear una orden siempre requiere un usuario humano con permiso.
- **Trazabilidad:** cada recomendación guarda `conversationId`, tools invocadas y fuentes; el evento `AiRecommendationGenerated` queda en auditoría y **no** cambia transacciones.

---

## 8. Operación, calidad y evolución

### 8.1 Pipeline de calidad (CI/CD)

1. Compilación y pruebas unitarias (JUnit 5) + pruebas de arquitectura (ArchUnit).
2. Pruebas de contexto y de integración (Testcontainers PostgreSQL/Kafka) para repositorios, outbox y consumidores.
3. Verificación de contrato OpenAPI (diff incompatible rompe el build) y pruebas de contrato con stubs de ERP/CRM.
4. Migraciones Flyway: validación de checksums y prueba de migración limpia en base vacía.
5. SAST, escaneo de dependencias y de imagen; análisis de secretos.
6. Despliegue por ambientes con migraciones compatibles hacia atrás y feature flags.

### 8.2 Observabilidad y SLO (objetivos propuestos a validar)

- **OpenTelemetry + Micrometer:** trazas distribuidas con `correlationId` propagado de la API a los eventos; métricas RED (rate, errors, duration) por módulo y por endpoint; logs estructurados con `tenantId`.
- **Indicadores clave:** lag del outbox, tamaño de DLQ, reintentos por endpoint, conflictos de bloqueo optimista, tiempo p50/p95 de `POST /api/v1/pricing/calculations` y `POST /orders`, porcentaje de órdenes sin `OrderConfirmed` en N minutos.
- **SLO (fijados en `05_robustez.md` §9.1):** 99,9 % mensual de disponibilidad de lectura de catálogo; p95 de `POST /api/v1/pricing/calculations` < 500 ms; p95 de confirmación de orden < 2 s y éxito ≥ 99,5 %; lag del outbox p95 < 5 s (máximo 60 s); DLQ vacía en régimen; 0 pérdida de orden confirmada y 0 sobreventa (objetivos duros, con alerta inmediata).

### 8.3 Resiliencia y recuperación

- PostgreSQL con copias base + WAL y **PITR**; pruebas de restauración periódicas.
- Kafka con replicación 3 y DLQ monitoreada; runbook de replay.
- RTO/RPO: **RTO ≤ 2 h / RPO ≤ 5 min** para el núcleo transaccional, con simulacro de restauración mensual y evidencia (`05` §9.3); a confirmar con operación.
- Pruebas de carga (temporada de compras, renovaciones masivas) y de caos (caída de ERP, de Kafka, de un fabricante) antes de producción.

### 8.4 Evolución: cuándo extraer un servicio y cómo convivir con lo actual

**Señales para extraer** (no antes): escalamiento desigual medido, autonomía de equipos, ciclo de release distinto o límite de cumplimiento. Candidatos naturales: **Pricing** (motor de reglas de alto cambio), **Order Management** (orquestación multi-fabricante), **Subscription/Entitlement** (ciclo de vida cloud). El copiloto ya nace separado.

**Convivencia:** el marketplace actual (CSP Store / Marketplace) y el nuevo núcleo coexisten tras un gateway; se migran capacidades por orden de valor (partner y catálogo → pricing → cotización → orden → suscripción) con feature flags, doble escritura temporal solo si es imprescindible y reconciliación diaria de diferencias.

---

## 9. Riesgos arquitectónicos y mitigaciones

| Riesgo | Señal temprana | Mitigación |
|---|---|---|
| Reescritura big-bang | "Primero migramos todo y luego lanzamos" | Entregas por fase, convivencia y feature flags |
| Doble fuente de verdad con ERP/CRM | Dos cifras distintas de cartera o pipeline | Contratos de propiedad de datos explícitos y reconciliación |
| Eventos sin idempotencia | Órdenes duplicadas en ERP tras reintento | `eventId` + tabla de deduplicación + pruebas de reenvío |
| Sobreingeniería distribuida | Kafka/K8s antes de tener pedidos reales | Monolito modular, Kafka solo para integración externa |
| Fuga multi-tenant | Prueba negativa fallando en CI | Tenant derivado del token, pruebas de aislamiento bloqueantes |
| Precio opaco o inconsistente | Reclamos del canal por diferencias de precio | `PriceCalculation` explicable y versionado; caché con invalidación por evento |
| Catálogo multi-fabricante heterogéneo | Atributos incomparables entre fabricantes | Modelo de atributos normalizado + atributos específicos por fabricante |
| Copiloto alucinando | Respuesta con precio/stock sin tool | Tool calling obligatorio, validación de campos numéricos, evals y HITL |
| Prorrateo y renovaciones mal calculados | Diferencias de centavos en facturas | Reglas de redondeo explícitas, fechas efectivas y zona horaria del contrato |
| Cuellos por aprobaciones manuales | Cotizaciones detenidas esperando aprobador | Umbrales por rol, delegación y visibilidad de la cola de aprobación |

---

## 10. Plan de macro-fases

Esta sección es el mapa de las **4 macro-fases** que ordenan el alcance; no es el plan de ejecución. La descomposición ejecutable —**14 etapas (E1–E14), 51 paquetes de backend (WF-01…WF-51), 8 paquetes de frontend para el portal del reseller (FE-01…FE-08), 10 gates (G0–G9) y 192 sesiones de 2 h** (160 backend + 32 portal), con DoR/DoD, secuencia de migraciones V2–V18, rebanadas de demo 24–27 dic, horizonte de 90 días y alcance negativo— vive en `06_plan_implementacion_detallado.md` y `11_frontend_portal.md`.

### 10.1 Cómo leer el plan y Definition of Done

Las 4 fases no cambian el alcance: **los 24 módulos siguen en el mapa**; las fases solo ordenan la construcción. Cada módulo, al cerrarse, debe entregar los 10 artefactos del plan maestro §6: explicación comercial, bounded context y agregados, modelo de datos, entidades Java, APIs REST y contratos, servicios Spring Boot, reglas/errores/eventos, pruebas unitarias y de integración, integración con sistemas externos y documentación para defender la decisión.

**Criterio de salida de una fase (Definition of Done):** (1) agregados con invariantes y pruebas en verde; (2) migraciones Flyway aplicadas desde cero; (3) endpoints documentados en OpenAPI; (4) eventos publicados vía outbox y consumidos por al menos un consumidor de prueba; (5) documentación actualizada en `docs/`; (6) demo reproducible de punta a punta de lo construido.

### 10.2 Las 4 fases en una tabla

| Fase | Etapas y paquetes (`06`) | Módulos numerados | Migraciones | Entregable al cerrar | Criterio de salida medible |
|---|---|---|---|---|---|
| **1 — Fundaciones comerciales** | E1–E4 · WF-01…14 | 9 módulos: 1, 2, 3, 4, 5, 8, 19, 23, 24 | V1 (existe) → V8 | Arnés, contrato de error, RLS, red comercial, catálogo publicado, identidad y auditoría | Un reseller autorizado existe con contrato vigente, catálogo filtrado por autorización y aislamiento probado (gates G0–G2) |
| **2 — Motor transaccional** | E5–E8 · WF-15…30 | 8 módulos: 6, 7, 9, 10, 11, 12, 13, 14 | V9 → V14 | Pricing, descuentos, inventario, carrito, cotización versionada, orden, crédito, idempotencia y outbox | Una orden de 50 portátiles se cotiza con precio explicable, reserva stock y confirma con outbox; doble `POST` → una orden (G3–G4) |
| **3 — Ingresos recurrentes y cumplimiento** | E9–E12 · WF-31…43 | 7 módulos: 15, 16, 17, 18, 20, 21, 22 | V15 → V18 | Facturación, suscripciones, logística e integraciones ERP/CRM/fabricantes con DLQ y reconciliación | Suscripción con prorrateo y entitlement conciliado; ERP caído no pierde la orden; replay de DLQ (G5–G6) |
| **4 — Inteligencia y operación** | E13–E14 · WF-44…51 | Copiloto, MCP, RAG, agentes, gobernanza + operación (no numerados en el mapa de 24) | — | Copiloto con tools, citas y evals; Docker, CI, observabilidad, K8s, respaldo | Stack levantado con un comando; 0 precios inventados en el golden set; pipeline bloqueante (G7–G8) |

### 10.3 Fase 1 — Fundaciones comerciales (E1–E4)

**Objetivo:** que exista la *base de confianza* del canal: quién es quién, qué puede comprar, a qué precio base y con qué contrato, con evidencia auditable.

**Orden de ejecución:** E1 → E4 → E2 → E3 (`06` §4). E4 (identidad, autorización y auditoría) va antes de E2 para que la red comercial nazca con JWT, `@Audited` y `403 NOT_AUTHORIZED`.

| Etapa | Paquetes | Qué queda construido | Criterio de aceptación |
|---|---|---|---|
| E1 — Plataforma y contrato técnico | WF-01…04 | Arnés ArchUnit + Testcontainers, catálogo de errores RFC 9457 y OpenAPI, esquema transversal (`outbox_event` ampliado, `inbox_message`, `idempotency_record`, cadena de auditoría), RLS y ciclo de vida del tenant | `mvn verify` verde en base vacía; tenant B sobre un id de A → `404`; sin `app.tenant_id` → 0 filas (G0) |
| E2 — Red comercial | WF-05…08 | Fabricantes, programas, autorizaciones y certificaciones; proveedores y costos; partners, contactos, direcciones y end customers; contratos con reglas y compromisos | Autorización vencida o territorio distinto → `403`; `unitCost` invisible para el reseller; contrato vencido no devuelve reglas |
| E3 — Catálogo y publicación | WF-09…11 | Catálogo, categorías y atributos; producto, SKU, bundles y documentos; publicación, búsqueda y elegibilidad por partner | Búsqueda «16 GB / 512 GB» devuelve solo SKU autorizados del partner; `ProductPublished` en `outbox_event` (G1) |
| E4 — Identidad, autorización y auditoría | WF-12…14 | OAuth2/JWT y `TenantContext`, RBAC + ABAC con `AccessPolicy`, `@Audited` y cadena de hash verificable | Sin token → `401`; matriz rol × acción; `POST /audit/verify` detecta una fila alterada (G2) |

**Criterios de salida:** un reseller autorizado puede autenticarse, ver solo su catálogo autorizado y su contrato vigente; un intento de acceso cruzado queda denegado y auditado.
**Demo:** tenant A crea un partner; tenant B recibe `404`; alta de fabricante y proveedor → contrato con regla de descuento → producto/SKU publicado → búsqueda filtrada por partner.
**Riesgos:** modelar el catálogo multi-fabricante con atributos propios demasiado pronto; acoplar `Contract` a `Pricing` antes de tiempo.

### 10.4 Fase 2 — Motor transaccional (E5–E8)

**Objetivo:** convertir intención en compromiso: precio explicable, disponibilidad confiable, cotización versionada, orden idempotente.

| Etapa | Paquetes | Qué queda construido | Criterio de aceptación |
|---|---|---|---|
| E5 — Pricing Engine y descuentos | WF-15…18 | `PriceCalculation` inmutable con `breakdown` de 7 pasos e `inputsHash`; resolución de lista, reglas y precedencia; `DiscountPolicy` y `DiscountRequest` con aprobación segregada; moneda, impuestos y redondeo | `POST /api/v1/pricing/calculations` devuelve `breakdown`, `priceListVersion`, `validUntil`; replay idéntico; dos aprobaciones concurrentes → una `200` y una `409` (G3) |
| E6 — Inventario y disponibilidad | WF-19…21 | `InventoryNode`, `StockItem` con `CHECK`, `StockReservation` con `UPDATE` condicional, `AvailabilityPromise` con `observedAt`, job de expiración | Dos hilos por el último ATP → uno gana; reserva vencida liberada una sola vez; agregar línea con 0 ATP → `409 INSUFFICIENT_ATP` |
| E7 — Carrito, cotización versionada e idempotencia HTTP | WF-22…24, WF-29 | `Cart` con recálculo y expiración, `Quote`/`QuoteVersion` inmutable con `snapshotHash`, aprobación y vigencia, filtro de idempotencia HTTP | `PUT`/`PATCH` sobre una versión → `405`; cambiar cantidad crea v2; `POST /orders` sin `Idempotency-Key` → `400`; misma clave con otro cuerpo → `422` (G4) |
| E8 — Orden, crédito y consistencia transaccional | WF-25…28, WF-30 | Conversión única a orden, `SalesOrder` con máquina de estados e historial, libro de cupo, PO de cliente y proveedor, outbox + relay + inbox | Confirmación concurrente → una gana y la otra `409` (`ILLEGAL_STATE_TRANSITION` al releer o `CONCURRENT_MODIFICATION`); doble `POST /orders` → una orden; rollback no deja evento; relay caído republica sin doble efecto (G4) |

**Criterios de salida:** el flujo cotizar → aprobar → ordenar → reservar → confirmar funciona de punta a punta con precio explicable, sin sobreasignación y con evento publicado.
**Demo:** 50 portátiles, descuento que exige aprobación, orden idempotente y reserva que expira liberando stock.
**Riesgos:** meter reglas de descuento dentro de la cotización; recalcular precio en la orden en lugar de congelar el de la versión aceptada.

### 10.5 Fase 3 — Ingresos recurrentes y cumplimiento (E9–E12)

**Objetivo:** que el sistema sostenga el negocio recurrente y el ciclo de cumplimiento, y que tolere fallos de los sistemas externos.

| Etapa | Paquetes | Qué queda construido | Criterio de aceptación |
|---|---|---|---|
| E9 — Facturación | WF-31…33 | `Invoice` con líneas, impuestos, moneda y redondeo; `CreditNote`; `PaymentAllocation`; numeración; cartera y vencimiento | `sum(line.total) = invoice.total`; factura `ISSUED` no se modifica; nota crédito > saldo → `422`; job de vencimiento idempotente (G5) |
| E10 — Suscripciones y renovaciones | WF-34…37 | `Subscription`, `SeatChange` con prorrateo ACT/365, `Entitlement`, `Renewal`, `CommitmentConsumption`, saga de aprovisionamiento con `PROVISIONING_FAILED` | 12 días sobre 365 prorratea exacto; asientos distintos bloquean activación; 5 fallos del fabricante → `PROVISIONING_FAILED` sin factura (G5) |
| E11 — Logística y fulfillment | WF-38…39 | `Shipment` con seriales y `TrackingEvent`, `ProofOfDelivery`, `Rma` y compensaciones | Serial en dos envíos activos → `409`; entrega parcial deja la orden `PARTIALLY_FULFILLED`; RMA repone stock o acredita (G6) |
| E12 — Integraciones ERP, CRM y fabricantes | WF-40…43 | Marco de integración (timeout, reintentos idempotentes, circuit breaker, DLQ), adaptadores ERP/CRM/fabricantes, reconciliación programada | ERP caído → orden `CONFIRMED` local y una sola entrega al volver; DLQ con replay; `ReconciliationMismatch` con evidencia (G6) |

**Criterios de salida:** suscripción activada con entitlement; prorrateo correcto; integración con al menos un consumidor por evento; reconciliación detecta una orden sin confirmar.
**Demo:** 100 asientos con cambio de asientos y renovación; matar el consumidor ERP y mostrar recuperación sin pérdida.
**Riesgos:** acoplar el modelo de suscripción al contrato de un solo fabricante; intentar "exactly once" en lugar de idempotencia.

### 10.6 Fase 4 — Inteligencia y operación (E13–E14)

**Objetivo:** que la plataforma se opere con evidencia y que la IA sume sin comprometer la verdad transaccional.

| Etapa | Paquetes | Qué queda construido | Criterio de aceptación |
|---|---|---|---|
| E13 — Copiloto de ventas con IA | WF-44…47 | Servicio FastAPI con las 10 tools de lectura (las 9 de negocio de WF-44 más `search_knowledge`, con token del usuario), RAG con citas sobre pgvector, `draft_quote` con HITL, golden set, red teaming y trazas | 0 precios inventados; el borrador no persiste sin confirmación; exactitud de tool ≥ 98 %, citas válidas ≥ 95 % (G7) |
| E14 — Operación, CI/CD y continuidad | WF-48…51 | Docker Compose y Dockerfiles, pipeline con gates de robustez, OpenTelemetry y dashboards, K8s/Helm, PITR y runbooks | `docker compose up` + smoke; pipeline rojo ante violación ArchUnit; restauración medida con RTO ≤ 2 h / RPO ≤ 5 min (G8) |

**Criterios de salida:** el stack se levanta con un comando; el copiloto no puede responder precio sin tool; hay runbook de incidentes y tablero de SLO.
**Riesgos:** copiloto como demo sin evals; Kubernetes antes de que el stack local sea reproducible.

### 10.7 Trazabilidad módulo → fase (24 módulos)

| Fase | Módulos (número del mapa de `02_modelo_dominio_completo.md` §3) | Total |
|---|---|---|
| 1 — Fundaciones | 1 Multi-tenancy · 2 Fabricantes · 3 Proveedores · 4 Catálogo · 5 Productos y SKU · 8 Contratos · 19 Clientes · 23 Seguridad · 24 Auditoría | 9 |
| 2 — Motor transaccional | 6 Pricing Engine · 7 Descuentos · 9 Inventarios · 10 Disponibilidad · 11 Carrito · 12 Cotizaciones · 13 Órdenes de compra · 14 Order Management | 8 |
| 3 — Ingresos recurrentes y cumplimiento | 15 Facturación · 16 Suscripciones · 17 Renovaciones · 18 Logística · 20 Integración ERP · 21 Integración CRM · 22 Integración con fabricantes | 7 |
| 4 — Inteligencia y operación | AI Sales Copilot, MCP tools, RAG, agentes y orquestación, evaluación y gobernanza de IA; observabilidad, CI/CD, Docker, Kubernetes, alta disponibilidad y endurecimiento | Transversal |

### 10.8 Estado al cierre del 24 de diciembre

- **Hecho (documentación):** `00_plan_maestro.md`, `01_modelo_negocio.md`, `02_modelo_dominio_completo.md`, este documento, `04_diagramas_uml.md` (28 diagramas, alineado con robustez), `05_robustez.md` (17 propiedades verificables P-01…P-17) y `06_plan_implementacion_detallado.md` (14 etapas, 51 paquetes de backend + 8 FE de portal, 10 gates, 192 sesiones), más el sitio HTML.
- **Hecho (código):** `marketplace-core` con `Tenant`, `Partner`, `Product`, `Sku`, `PriceList`, `PriceListItem`, `Money`, `V1`–`V3`, `V14` y `V14_1`, `SalesOrder` (WF-26/WF-29), RLS, idempotencia HTTP, outbox/inbox y relay/sweeper/replay (WF-30 en código) y **106 pruebas en verde** (0 fallos, 0 omitidas). La prueba de integración PostgreSQL de WF-30 está pendiente.
- **Siguiente bloque:** cerrar la prueba de integración de WF-30 (8 criterios); después E4 → E2 → E3 según `06` §4–§8 (el primer commit ya existe: línea base `d89ed04` del 24-dic-2026).
- **Hecho (documentación ampliada, 25-dic):** `07_plan_90_dias.md`, `08_ai_copilot_y_mcp.md`, `09_integraciones_y_progress.md`, `10_story_bank.md`, `11_frontend_portal.md` (track FE, 8 paquetes, 32 S, gate G9), `diccionario_datos.html` (extraído de `02` §3, §4 y §6) y el tablero `progreso_implementacion.html` desde `PROGRESO.md`.
- **Planificado, no iniciado:** etapas E2–E14 (E4 es la siguiente tras cerrar WF-30), track FE (FE-01…FE-08) y repos `frontend/` (Next.js), `ai-copilot/`, `erp-integration/`, `infra/`; queda pendiente `12_prueba_tecnica/`.
- **Pendiente de higiene:** repositorio git sin commit inicial (todo sin rastrear).

---

## 11. Preguntas abiertas para el descubrimiento

1. ¿Cuál es hoy el alcance real del Marketplace: CSP Store, marketplace Adobe, catálogo de hardware o una plataforma nueva?
2. ¿Quién es el usuario primario: comprador del reseller, ejecutivo comercial de Nexsys, gerente de cuenta o cliente final?
3. ¿Cuáles son los sistemas de registro para partner, producto, precio, inventario, orden, factura y suscripción?
4. ¿Qué parte del proceso actual se hace por portal de fabricante, correo, Excel o teléfono?
5. ¿Dónde están los principales errores o reprocesos: precio, stock, crédito, facturación, aprovisionamiento o renovaciones?
6. ¿Qué significa "éxito" a 90 días y a 12 meses: adopción de resellers, tiempo de cotización, margen, GMV, renovaciones, reducción de trabajo manual?
7. ¿Qué restricciones de seguridad, datos, país, facturación electrónica y aprobación comercial deben cumplirse?
8. ¿Qué producto Progress se usa, quién es el dueño y existe ya una interfaz o solo acceso a base de datos?
9. ¿Qué volumetría se espera (resellers activos, SKUs, órdenes/día, asientos) para dimensionar búsqueda, caché y particionado?
10. ¿Qué nivel de autonomía se espera del copiloto y qué aprobaciones humanas son obligatorias por política?

---

## 12. Cómo defender esta arquitectura en tres minutos

1. **Problema (30 s):** "Nexsys vende a través de resellers con dos economías distintas —hardware y suscripción— y la verdad está repartida entre ERP, CRM y fabricantes. El marketplace no debe reemplazarlos: debe coordinar la intención comercial con precio, disponibilidad y trazabilidad."
2. **Forma de la solución (45 s):** "Propongo un monolito modular Spring Boot con PostgreSQL: los módulos reflejan los bounded contexts del dominio. El outbox transaccional publica a Kafka solo hacia fuera; el copiloto va separado en FastAPI y solo consulta tools."
3. **Decisiones y trade-offs (60 s):** "Elegí monolito modular sobre microservicios porque las fronteras aún no son estables y las invariantes entre precio, cotización, orden y stock son fuertes; extraeré Pricing u Order Management cuando haya una señal medida. El ERP sigue siendo dueño de la contabilidad: acepto consistencia eventual a cambio de cero pérdida de órdenes."
4. **Riesgos y gobierno (30 s):** "Los riesgos son doble fuente de verdad, fuga entre tenants y un LLM inventando datos. Los mitigo con propiedad de datos explícita, aislamiento probado en CI y tool calling obligatorio con evaluación y human-in-the-loop."
5. **Estado y siguiente paso (15 s):** "Tengo el dominio documentado, 28 diagramas UML, 17 propiedades de robustez con su prueba y un plan de 14 etapas con 51 paquetes de backend, 8 de portal y 10 gates; en código hay 106 pruebas verdes sobre aislamiento, contrato de error, idempotencia, orden y outbox, y la prueba de integración del relay de WF-30 está pendiente. El repositorio ya tiene línea base y fix pack de coherencia; el siguiente bloque es cerrar esa prueba y después seguir E4 → E2 → E3."

> **Regla de honestidad:** todo lo anterior es **propuesta**, salvo lo que se pueda mostrar en el repositorio: `marketplace-core`, `docs/` y las pruebas. Si preguntan "¿lo has hecho?", la respuesta es "he construido este núcleo y esta documentación; mi propuesta para Nexsys es…".
