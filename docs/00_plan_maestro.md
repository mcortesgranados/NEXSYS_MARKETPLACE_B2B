# Plan maestro de preparación — Nexsys de Colombia
## Cargo: Senior Forward Deployed Engineer
### Entrevista presencial: lunes 28 de diciembre de 2026, 8:30 a. m.

---

## 1. Tesis de preparación

El objetivo es construir **un marketplace B2B completo hasta donde el tiempo lo permita**: todos los módulos del alcance, por fases, con un núcleo operativo amplio y el resto implementado o documentado con el mismo nivel de diseño. No vamos a un demo ni a un solo vertical slice; el vertical slice es solo la primera fase de un producto que debe cubrir todo el recorrido comercial.

La meta es ambiciosa y el tiempo es corto. Por eso el alcance no se recorta: se ordena. Primero se estabiliza el camino que produce ingresos y después se amplía el ciclo de vida, la integración, la operación y la inteligencia artificial.

Al finalizar, Manuela debe poder demostrar cuatro cosas:

1. **Traduce negocio en dominio:** entiende que Nexsys es un mayorista de valor agregado y que su cliente principal es el reseller, no el consumidor final.
2. **Toma decisiones arquitectónicas con trade-offs:** sabe cuándo un monolito modular es mejor que microservicios y cómo evolucionar sin reescribir.
3. **Ejecuta y opera:** puede mostrar código Java/Spring Boot, una API, pruebas, eventos, Docker y una historia de despliegue.
4. **Usa IA con gobernanza:** diseña un copiloto que recomienda y prepara cotizaciones, pero nunca inventa precios, inventario, crédito ni estados.

La preparación se evaluará con una pregunta práctica: **¿puedes defender cada afirmación durante tres minutos ante un CTO y un panel de arquitectos, distinguiendo lo que has hecho de lo que propones?**

---

## 2. Hallazgo de investigación que cambia el enfoque

Nexsys de Colombia se presenta oficialmente como **mayorista de valor agregado** en soluciones de tecnología de información, con una cadena de distribución compuesta por **resellers, VARs, ISVs e integradores de sistemas**; declara relación con más de 50 fabricantes. Su misión es llevar soluciones de fabricantes al mercado a través de una red de socios de negocio.

Además, **Nexsys ya opera un marketplace para canales**: el **Nexsys CSP Store / Nexsys Marketplace**, orientado a compra de productos y servicios cloud por suscripción mensual o anual. La documentación pública del marketplace de Adobe indica:

- Solo puede comprar un **reseller/canal autorizado** de Nexsys.
- Se opera con **línea de crédito** y facturación en **USD**.
- Se emite **una factura por cada orden de compra** enviada.
- Existen **cargos proporcionales** por asientos adicionales, productos con cargo total, ventana de cancelación, renovaciones automáticas y compromisos trienales (3YC).
- Hay restricciones de **territorio**, **segmento gobierno** y requisitos de certificación.

**Implicación:** el problema no es "crear un marketplace desde cero". El problema probable es **evolucionar, unificar o escalar una plataforma existente** que convive con ERP, CRM, portales de fabricantes, facturación y crédito. En la entrevista hay que preguntar para confirmar, no asumir.

> No confundir con `nexsys.com.co`, un sitio que se presenta como automatización e IA. La operación de distribución de tecnología y la dirección de Cota coinciden con `nexsysla.com/co` y el directorio de socios de Intel.

Fuentes oficiales consultadas el 23-dic-2026:
- [Nexsys — Quiénes somos](https://nexsysla.com/co/quienes-somos/)
- [Nexsys — Nuestra historia](https://nexsysla.com/co/quienes-somos/nuestra-historia/)
- [Nexsys — Marketplace / preguntas frecuentes](https://nexsysla.com/co/centro-de-ayuda/preguntas-frecuentes/marketplace/)
- [Nexsys — Condiciones comerciales Adobe Marketplace](https://nexsysla.com/co/centro-de-ayuda/condiciones-comerciales/marketplace/)
- [Intel — Nexsys de Colombia](https://www.intel.com/content/www/us/en/partner/showcase/storefront/a5S3b0000004uUqEAI/nexsys-de-colombia.html)

---

## 3. Estrategia de priorización

La siguiente prioridad es una estimación estratégica de estudio, no una ponderación oficial de Nexsys.

| Prioridad | Foco | Peso de estudio | Por qué |
|---|---|---|---|
| 1 | Marketplace B2B y lógica comercial | 35% | Es el corazón del negocio y del cargo. |
| 2 | Java 17 / Spring Boot 3 / APIs / arquitectura | 25% | Es el lenguaje principal de la prueba y de muchas plataformas empresariales. |
| 3 | IA: agentes, RAG, MCP, evals, gobernanza | 15% | Es el diferenciador del rol, pero debe estar anclado a datos transaccionales. |
| 4 | Integraciones ERP/CRM, Kafka, Progress | 10% | Es donde se gana o se pierde un Forward Deployed Engineer. |
| 5 | Cloud, Docker, Kubernetes, seguridad, observabilidad | 10% | Se espera criterio, no una certificación improvisada. |
| 6 | Liderazgo, gestión de proyectos, incidentes | 5% | Se evalúa en entrevista y en el plan de 90 días. |

**Regla de energía:** si el tiempo se agota, se protege el núcleo transaccional + arquitectura + narrativa, pero el alcance se mantiene completo en el diseño. Lo que se recorta es la profundidad de implementación de un módulo, no su existencia en el mapa.

---

## 4. Arquitectura de la preparación: módulos y entregables

| ID | Módulo | Pregunta que responde | Entregable | Hecho cuando... |
|---|---|---|---|---|
| M0 | Posicionamiento y encaje | ¿Por qué Manuela, viniendo de otra experiencia, puede resolver este cargo? | Brief de posicionamiento + 6 historias STAR + 8 preguntas de descubrimiento | Puede contarlo en 2 minutos sin sonar a disculpa. |
| M1 | Negocio y dominio | ¿Cómo gana dinero Nexsys y qué reglas debe respetar el software? | `docs/01_modelo_negocio.md` + mapa de actores + 15 reglas de negocio | Puede explicar hardware y suscripción sin confundir términos. |
| M2 | Núcleo Marketplace | ¿Cómo se construyen todos los módulos comerciales del marketplace? | Repo Java 17/Spring Boot 3 con PostgreSQL, Flyway, OpenAPI, pruebas y módulos por bounded context | Un reseller cotiza, ordena y el sistema cubre el ciclo comercial completo. |
| M3 | Arquitectura e integraciones | ¿Cómo se conecta con ERP, CRM, fabricantes y Kafka sin acoplarse? | Diseño en `docs/03_analisis_y_arquitectura.md` (ADR, eventos, fallos) y plan en `06_plan_implementacion_detallado.md` E12 (WF-40…43) + outbox y consumidor Kafka con DLQ | Puede mostrar el flujo y matar un consumidor sin perder el evento. |
| M4 | AI Sales Copilot | ¿Cómo usar LLM, RAG, MCP y agentes sin inventar datos? | Diseño en `03` §7, `08_ai_copilot_y_mcp.md` y paquetes WF-44…47 de `06`; + FastAPI + tools + set de evaluación | El copiloto recomienda y prepara borrador de cotización, pero el precio viene del Pricing Engine y nada se persiste sin confirmación humana. |
| M5 | Cloud, DevOps y seguridad | ¿Cómo se despliega, observa y asegura? | Docker Compose + CI + manifiestos K8s + threat model + dashboard | Levanta el stack con un comando y muestra trazas/métricas. |
| M6 | Prueba técnica simulada | ¿Cómo rinde bajo presión en 120 minutos? | Simulación cronometrada + evaluación + solución de referencia | Entrega un diseño funcional y justifica decisiones. |
| M7 | Entrevista Senior/Lead | ¿Cómo defiende decisiones y resuelve ambigüedad? | Story bank + banco de preguntas + simulaciones orales | Responde con estructura, ejemplo y trade-off. |
| M8 | Primeros 90 días | ¿Qué haría en el cargo y cómo mediría el éxito? | `docs/07_plan_90_dias.md` + presentación de 10 minutos; el horizonte de 90 días está dimensionado en `06` §10 | Tiene diagnóstico, objetivos, riesgos y métricas. |

---

## 5. Ruta realista hasta la entrevista

**Hoy es 24 de diciembre; la entrevista es el 28 a las 8:30 a. m.** El calendario operativo es el de `06_plan_implementacion_detallado.md` §9 (rebanadas R1–R4, sesiones y paquetes). La tabla siguiente es solo su vista de un párrafo: la unidad de trabajo es el paquete WF de `06`, no el bloque M. Si un día se cae, se protege el orden: arnés y contrato → RLS y aislamiento → orden idempotente → outbox → el resto se declara diseñado.

| Día | Sesiones | Paquetes (`06` §5–§8) | Entregable al cerrar |
|---|---|---|---|
| Mié 23 (hecho) | 5 | WF-01 (3) + WF-02 (2) | `mvn verify` con ArchUnit y PostgreSQL; catálogo de errores y `openapi.json` |
| Jue 24 (hoy) | 12 | WF-03 (2) + WF-04 (3) + WF-26 (4) + WF-29 (3) | Esquema transversal y RLS con prueba A/B en 404 → **R1 cerrado**; `SalesOrder` y doble `POST /orders` con la misma clave → una orden; 106 pruebas |
| Vie 25 (festivo) | 4 | WF-30 (pruebas de integración) | Outbox con relay e inbox; rollback sin evento; relay caído sin doble efecto; orden por agregado → **R2 cerrado** (21 S) |
| Sáb 26 | — | Ensayo de demo y repaso de diseño | Guion de demo y tres historias; no se implementa nada nuevo |
| Dom 27 | — | Reserva y ensayo | — |
| Lun 28, 7:00 | — | Repaso de la demo y de tres historias | 8:30 entrevista |

R3 (no sobreventa) y R4 (precio determinista) suman 10 S más y **no están en el corte actual**: se presentan como diseñadas, con su prueba definida y su paquete. El detalle de qué se recorta primero está en `06` §9.1–§9.2.

### Si solo hay 2–3 horas por día

Prioridad absoluta:

1. M1: entender el negocio y las reglas.
2. M2: todos los módulos del núcleo comercial, con el mayor grado de implementación posible.
3. M4: diseño e implementación mínima del copiloto con tool calling y RAG.
4. M6: hacer el ejercicio 1 y el ejercicio 2 de la prueba.
5. M8: plan de 90 días y 6 historias STAR.

Los módulos que no alcancen implementación completa quedan con modelo de datos, entidades, APIs, reglas y pruebas definidas; no se eliminan del alcance.

---

## 6. Alcance completo y fases de construcción

### Historia de usuario principal

Un comprador de un reseller autorizado inicia sesión, busca "portátiles empresariales con 16 GB RAM y SSD de 512 GB", ve solamente productos disponibles para su partner, con precio personalizado, moneda, vigencia y disponibilidad con timestamp. Selecciona 50 unidades, solicita una cotización, recibe alternativas dentro de presupuesto, la cotización se aprueba según regla, y se convierte en una orden. La orden reserva disponibilidad, valida crédito, genera un evento de forma transaccional y el ERP la procesa de manera idempotente.

Esa historia es la primera fase. El alcance total incluye los **24 módulos** del marketplace, agrupados en cuatro fases:

### Fase 1 — Fundaciones comerciales

- Multi-tenancy.
- Gestión de fabricantes.
- Gestión de proveedores.
- Gestión de clientes: resellers, VARs, ISVs, integradores y end users.
- Contratos y condiciones comerciales.
- Seguridad y auditoría.
- Catálogo centralizado, productos y SKU.

> La correspondencia exacta módulo → etapa está en `02` §3 (columna Fase), `03` §10.7 y `06` §11.1. Inventario y disponibilidad (módulos 9 y 10) pertenecen a la Fase 2. Las viñetas de cada fase son capacidades: cuando una no tiene módulo numerado propio se indica con su WF.

### Fase 2 — Motor transaccional

- Pricing Engine.
- Descuentos comerciales y aprobaciones.
- Carrito.
- Cotizaciones versionadas.
- Órdenes de compra.
- Order Management.
- Inventarios (reservas, movimientos y backorder) — módulo 9.
- Disponibilidad (ATP con fecha y fuente) — módulo 10.
- Libro de crédito y cupo dentro de la orden — sin módulo numerado propio: se implementa en WF-27 (módulos 14 y 19).

### Fase 3 — Ingresos recurrentes y cumplimiento

- Facturación.
- Suscripciones.
- Renovaciones, prorrateo y cancelaciones.
- Logística y fulfillment.
- Integración ERP.
- Integración CRM.
- Integración con fabricantes.
- Portales/API de aprovisionamiento (capacidad de WF-43 dentro de los módulos 20–22; sin módulo numerado propio).
- Conciliación y cartera (capacidad de WF-33/WF-41; sin módulo numerado propio). Comisiones y rebates **no** tienen módulo en el mapa de 24 y quedan fuera del plan base hasta confirmar el requisito (`06` §3.7).

### Fase 4 — Inteligencia y operación

- AI Sales Copilot.
- MCP tools.
- RAG sobre catálogos, manuales y políticas.
- Agentes y orquestación.
- Evaluación, seguridad y gobernanza de IA.
- Observabilidad, CI/CD, Docker, Kubernetes, alta disponibilidad.
- Endurecimiento de seguridad y operación.

### Criterio de profundidad por módulo

Cada módulo debe entregar, como mínimo:

1. Explicación comercial.
2. Bounded context y agregados.
3. Modelo de datos y relaciones.
4. Entidades Java.
5. APIs REST y contratos.
6. Servicios Spring Boot.
7. Reglas, errores y eventos.
8. Pruebas unitarias y de integración.
9. Integración con los sistemas externos que correspondan.
10. Documentación para defender la decisión.

**Por qué este orden:** primero se estabiliza el camino que produce ingresos y después se amplía el ciclo de vida, la integración, la operación y la inteligencia artificial. El alcance no se recorta; se implementa por incrementos y se documenta con el mismo nivel de diseño lo que no alcance a codificarse.

---

## 7. Decisión arquitectónica inicial

### Punto de partida recomendado: monolito modular

Para el código de preparación y para el marketplace completo:

- **Un solo despliegue Spring Boot**, con módulos internos claros: `tenancy`, `identity`, `network`, `catalog`, `pricing`, `inventory`, `sales`, `ordering`, `billing`, `subscriptions`, `logistics`, `integration`, `audit` y `shared` (lista canónica en `06` §3.6).
- **PostgreSQL** como fuente transaccional del marketplace.
- **Outbox** en la misma transacción que la orden; un publicador envía a Kafka.
- **ERP/CRM** se integran por eventos y APIs, no se reemplazan.
- **Redis** solo si hay una necesidad medida (caché de catálogo, idempotencia, carrito). No por moda.
- **FastAPI** separado para el Copiloto, porque tiene otro ciclo de vida, otro lenguaje y otro perfil de escalamiento.

### Por qué no microservicios desde el día uno

- El equipo y el negocio aún no tienen fronteras estables.
- Aumenta costo de transacciones, pruebas, despliegue y observabilidad.
- El dominio tiene invariantes fuertes entre precio, cotización, orden, crédito y disponibilidad.
- Un monolito modular bien hecho permite extraer servicios cuando aparezcan razones concretas: escalamiento desigual, autonomía de equipos, ciclos de release distintos o límites de cumplimiento.

### Cuándo sí extraer

- **Pricing** si se vuelve un motor de reglas de alto cambio y alto volumen.
- **Order Management** si orquesta múltiples fabricantes, almacenes y flujos de fulfillment.
- **Subscription/Entitlement** si el ciclo de vida cloud crece y requiere despliegues independientes.
- **AI Copilot** ya nace separado por lenguaje y cadencia.

---

## 8. Reglas de trabajo para las siguientes sesiones

1. **Separar tres capas:** experiencia comprobada, propuesta arquitectónica y tema por estudiar. Nunca presentar una propuesta como experiencia.
2. **Cada clase termina en un artefacto:** documento, diagrama, código, prueba o guion de respuesta.
3. **Cada decisión debe tener:** contexto, alternativas, decisión, consecuencias y señal para revisar.
4. **Nada de IA que invente:** precios, stock, crédito, descuentos, estados y fechas salen de sistemas autorizados.
5. **Primero el dominio, después el framework.** Java y Spring Boot son medios; el modelo comercial es el activo.
6. **No optimizar para impresionar; optimizar para defender.** Es mejor un módulo completo y correcto que 24 módulos a medias; el alcance total se construye por incrementos con Definition of Done.

---

## 9. Entregables finales esperados

```text
NEXSYS_MARKETPLACE_B2B/
├─ docs/
│  ├─ 00_plan_maestro.md                  (este documento: tesis, módulos de preparación, rúbrica)
│  ├─ 01_modelo_negocio.md                (módulo 1 · tarjeta 02)
│  ├─ 02_modelo_dominio_completo.md       (módulo 2 · tarjeta 03)
│  ├─ 03_analisis_y_arquitectura.md/.html (módulo 3 · tarjeta 04)
│  ├─ 04_diagramas_uml.md/.html           (módulo 4 · tarjeta 05)
│  ├─ 05_robustez.md/.html                (módulo 5 · tarjeta 06)
│  ├─ 06_plan_implementacion_detallado.md/.html (módulo 6 · tarjeta 07)
│  ├─ 07_plan_90_dias.md/.html
│  ├─ 08_ai_copilot_y_mcp.md/.html
│  ├─ 09_integraciones_y_progress.md/.html
│  ├─ 10_story_bank.md/.html
│  ├─ 11_frontend_portal.md/.html         (track FE: portal del reseller)
│  ├─ diccionario_datos.html              (catálogo de entidades y tablas, generado de 02)
│  ├─ progreso_implementacion.html        (tablero de avance, generado de PROGRESO.md)
│  └─ 12_prueba_tecnica/                  (pendiente)
├─ marketplace-core/        # Java 17 + Spring Boot 3 + PostgreSQL
├─ frontend/                # Next.js + TypeScript, portal del reseller (pendiente; ver 11_frontend_portal.md)
├─ ai-copilot/              # Python + FastAPI + tool calling + RAG (pendiente)
├─ erp-integration/         # Kafka, outbox, idempotencia, DLQ (pendiente)
└─ infra/                   # Docker Compose, CI, K8s, observabilidad (pendiente)
```

> Los números de tarjeta del índice (04–13) van un dígito por delante del prefijo del archivo (`03_`–`11_`) porque las tarjetas 01–03 son el plan maestro y los dos módulos embebidos en `index.html`. El plan de 90 días ocupa `07_`; el track de frontend, `11_`; la tarjeta 13 es el tablero de progreso (`docs/progreso_implementacion.html`).

---

## 10. Rúbrica de autoevaluación

Usar escala 0–4. La preparación no está lista si algún criterio crítico queda por debajo de 3.

| Dimensión | 0–1 | 2 | 3 | 4 |
|---|---|---|---|---|
| Negocio | Repite definiciones | Distingue actores | Explica flujos y reglas | Detecta riesgos comerciales no obvios |
| Arquitectura | Dibuja cajas | Justifica tecnologías | Compara trade-offs y evolución | Anticipa fallos, costo y operación |
| Java/Spring | CRUD básico | Capas y DTOs | Dominio, transacciones, tests, errores | Diseño idiomático y fácil de defender |
| Datos | Tablas sueltas | Modelo normalizado | Invariantes, concurrencia, auditoría | Modelo evolutivo y reconciliación |
| Integraciones | Llama una API | Reintenta | Outbox, idempotencia, DLQ, contratos | Opera y reconcilia ante fallos parciales |
| IA | Prompt suelto | Tool calling | RAG, evals, límites, HITL | Métricas, gobernanza y costo |
| Seguridad | Login | Roles | Tenant, secretos, auditoría, OWASP | Modelo de amenazas y mínimo privilegio |
| Comunicación | Explica mal | Claro | Estructurado y honesto | Convincente ante CTO sin exagerar |

---

## 11. Riesgos de la preparación

| Riesgo | Señal | Mitigación |
|---|---|---|
| Voluntad de cubrir 24 módulos a medias | Muchos archivos, poca profundidad | Incrementos por módulo con Definition of Done y fases explícitas. |
| Sobreingeniería | Kafka, K8s y microservicios antes del dominio | Monolito modular primero; Kafka solo para integración justificada. |
| IA como decoración | El copiloto "calcula" precios | Tools obligatorias y respuesta basada en datos del motor. |
| Invención de experiencia | "Lideré un marketplace" sin evidencia | Usar "he construido componentes transferibles; mi propuesta para...". |
| Supuestos sobre Progress | "Nexsys usa OpenEdge" sin confirmar | Preguntar: producto, versión, dueño, interfaces, restricciones. |
| No practicar en voz alta | Saber en papel | Simulaciones cronometradas y respuestas de 90 segundos. |

---

## 12. Preguntas de alto valor para la entrevista

No son para demostrar que sabes; son para descubrir el terreno antes de proponer.

1. ¿Cuál es hoy el alcance real del Marketplace: CSP Store, marketplace Adobe, catálogo de hardware o una plataforma nueva?
2. ¿Quién es el usuario primario: comprador del reseller, ejecutivo comercial de Nexsys, gerente de cuenta o cliente final?
3. ¿Cuáles son los sistemas de registro para partner, producto, precio, inventario, orden, factura y suscripción?
4. ¿Qué parte del proceso actual se hace por portal de fabricante, correo, Excel o teléfono?
5. ¿Dónde están los principales errores o reprocesos: precio, stock, crédito, facturación, aprovisionamiento o renovaciones?
6. ¿Qué significa "éxito" a 90 días y a 12 meses: adopción de resellers, tiempo de cotización, margen, GMV, renovaciones, reducción de trabajo manual?
7. ¿Qué restricciones de seguridad, datos, país, facturación electrónica y aprobación comercial deben cumplirse?
8. ¿Qué producto Progress se usa, quién es el dueño, y existe ya una interfaz o solo acceso a base de datos?

---

## 13. Siguiente paso inmediato

El diseño del núcleo está cerrado en `01`–`06` (el estado real del código y del tablero, en `AI_CONTEXT.md` §3 y §7). El primer commit ya existe (línea base `d89ed04`, 24-dic-2026). El siguiente paso es cerrar la prueba de integración de **WF-30** (8 criterios de `06` WF-30); después, seguir E4 → E2 → E3 según `06` §4–§8. El orden, las pruebas de aceptación y el corte de demo por sesiones están en `06_plan_implementacion_detallado.md` §4, §6 y §9.
