# Módulo 0 y M7 — Story bank, posicionamiento y preguntas de descubrimiento

## Seis historias verificables, un guion de dos minutos y las preguntas que abren la conversación

> **Para qué sirve.** Es la respuesta preparada a «cuéntame de ti», «dame un ejemplo» y «¿qué preguntas tendrías?». Cada historia tiene una estructura STAR (Situación, Tarea, Acción, Resultado), una evidencia que se puede mostrar en el repositorio y una frase de cierre. Las historias de experiencia previa que no están documentadas en este workspace se dejan como plantilla para completar con hechos reales: **no se inventan**.

> **Regla de honestidad.** Todo lo que se afirma aquí como hecho es verificable en `docs/`, `outputs/` o `marketplace-core/`. Lo que es propuesta se dice como propuesta. Si preguntan «¿lo hiciste tú?», la respuesta honesta es: «he construido este repositorio y esta documentación con asistencia de IA; lo que defiendo es el criterio de las decisiones y sé mostrar cada artefacto».

---

## 1. Brief de posicionamiento (2 minutos)

**Versión base.** Se completa el primer párrafo con la experiencia real; el resto se puede decir tal cual.

> «Soy [rol actual o más reciente] con [años] de experiencia en [dominio verificable]. En los últimos días construí un repositorio de un marketplace B2B para un mayorista de tecnología: el modelo de negocio y el dominio de 24 módulos, la arquitectura con sus decisiones, 28 diagramas UML, 17 propiedades de robustez con su prueba y un plan de implementación en 14 etapas, 51 paquetes de backend, un track de 8 paquetes para el portal del reseller (Next.js + TypeScript) y 10 gates. Hay código Java 17 con Spring Boot 3 y PostgreSQL: un `SalesOrder` con máquina de estados, idempotencia HTTP, outbox transaccional y aislamiento multi-tenant con RLS, con 106 pruebas verdes contra PostgreSQL real.
>
> Me interesa este rol porque Nexsys no necesita que alguien reescriba su ERP: necesita a alguien que entienda el negocio, traduzca el problema a decisiones de arquitectura y acompañe la implementación con evidencia. Ya operan un marketplace de canal y tienen una red de resellers; mi propuesta es coordinar ese camino —precio, disponibilidad, cotización, orden— sin reemplazar los sistemas que ya son dueños de la contabilidad.
>
> No vengo a decir que sé todo de OpenEdge o de su operación: vengo a mostrar cómo trabajo: primero el dominio, después el framework; decisiones con trade-offs, pruebas que las demuestran y límites explícitos.»

**Cierre de 15 segundos si hay poco tiempo:** «Diseñé y llevé hasta prueba un núcleo transaccional B2B, con idempotencia, outbox y aislamiento por tenant; y tengo un plan de 90 días para llevarlo a Nexsys sin reemplazar el ERP.»

---

## 2. Las seis historias STAR

### Historia 1 — De 4 macro-fases a 59 paquetes ejecutables

- **Competencia:** descomposición de ambigüedad; planeación ejecutable; criterio de «terminado» verificable.
- **Situación:** el plan maestro tenía 4 macro-fases y 24 módulos, pero una fase no dice qué se escribe, en qué orden ni con qué prueba.
- **Tarea:** convertir un alcance de 24 módulos en trabajo que alguien pudiera ejecutar sin ambigüedad y defender ante un panel.
- **Acción:** descompuse el alcance en 14 etapas, 51 paquetes de backend (WF-01…WF-51), 8 paquetes de frontend para el portal del reseller (FE-01…FE-08) y 10 gates (G0–G9); cada paquete declara migración, tablas, agregado, endpoints, eventos, pruebas y la propiedad de robustez que protege; definí DoR, DoD, reglas de migración expand/contract y la secuencia de migraciones V1–V18; estimé 160 sesiones de backend y 32 de portal: 192 sesiones de 2 h en total. Con una sola persona, 192 sobre 195 de capacidad no deja holgura, así que propuse 16 semanas con 48 S de holgura (20 %) o 90 días difiriendo E13 y E11 (172 S, 23 de holgura).
- **Resultado:** un plan con aritmética explícita y trazabilidad 24 módulos → etapa → paquete: 4+4+3+3+4+3+4+5+3+4+2+4+4+4 paquetes de backend por etapa, 8 FE y 192 sesiones en total; los 24 módulos tienen etapa y al menos un paquete; las 17 propiedades tienen un paquete dueño; el portal tiene su propio gate.
- **Evidencia:** `docs/06_plan_implementacion_detallado.md` §1, §4, §11; `docs/11_frontend_portal.md`; `docs/00_plan_maestro.md` §6.
- **Si preguntan «¿no es microgestión?»:** «No se gestiona con 59 tareas sueltas: se gestiona con 14 gates y un gate de portal. Los paquetes sirven para estimar y para saber qué prueba demuestra cada incremento.»
- **Cierre:** «Si una etapa no cierra con un comando, no es una etapa; es una opinión.»

### Historia 2 — La auditoría que encontró 12 inconsistencias antes de programar

- **Competencia:** rigor analítico; revisión independiente; priorizar por riesgo; tomar decisiones y corregirlas con evidencia.
- **Situación:** después de tres pasadas de diseño, los documentos 00–06 parecían listos. Antes de empezar la implementación me propuse auditarlos contra sí mismos y contra el código.
- **Tarea:** verificar coherencia y estado real, no confirmar que todo estaba bien.
- **Acción:** revisé los seis documentos completos, cruzando conteos y referencias con scripts (paquetes, eventos, códigos de error, sesiones), ejecuté la suite con PostgreSQL real y el build de la documentación; encontré 12 hallazgos que condicionaban la implementación y 15 menores: por ejemplo, el código emitía `OrderPlaced` al crear el `DRAFT` mientras el documento lo situaba al confirmar; `PaymentReceived` tenía dos productores; el job de reservas vencidas dejaba un estado `RELEASED` donde el modelo decía `EXPIRED`; y al catálogo de errores le faltaba un código que el código sí usaba.
- **Resultado:** corrigí los 12 y los 15 en un solo bloque: renombré eventos y ajusté la prueba, asigné dueños únicos a los eventos, alineé el esquema de cupo y auditoría, añadí el código faltante, reordené E4 antes de E2 y dejé el plan de una sesión de 2 h; todo con 106 pruebas verdes y los HTML regenerados.
- **Evidencia:** `outputs/auditoria_diseno_2026-12-24.md`; `AI_CONTEXT.md` §7; commits `d89ed04` y `ceb6ba5`.
- **Si preguntan «¿por qué no lo viste antes?»:** «Porque estaba demasiado cerca del diseño. La revisión funcionó cuando dejé de preguntar «¿está bien?» y empecé a preguntar «¿qué número no cuadra y qué dueño tiene este campo?».»
- **Cierre:** «Una revisión que no encuentra nada es una revisión que no buscó.»

### Historia 3 — Una orden, un evento: idempotencia y outbox

- **Competencia:** diseño transaccional; concurrencia; integración fiable; pruebas de fallo.
- **Situación:** en un marketplace B2B, un reintento del navegador o del cliente HTTP puede duplicar una orden; y si el evento se publica después de confirmar la transacción, una caída deja la orden sin propagar.
- **Tarea:** garantizar que la misma orden no se cree dos veces y que una orden confirmada nunca quede sin evento.
- **Acción:** implementé el `SalesOrder` como agregado con máquina de estados de 12 estados, `@Version` y reintento optimista; un filtro HTTP de idempotencia con clave, huella de la petición y récord con TTL; el evento se escribe en la misma transacción que el cambio de estado (`outbox_event`), con índice único por `(tenant_id, key)` y por `quote_version_id`; un relay con `FOR UPDATE SKIP LOCKED` publica, reintenta y deja evidencia; el consumidor deduplica por `eventId` en `inbox_message`.
- **Resultado:** dos `POST /orders` concurrentes con la misma clave producen una sola orden y respuestas iguales; dos confirmaciones concurrentes dan `200` y `409` con una sola orden confirmada; el rollback no deja evento; el relay caído no duplica efecto al volver. 106 pruebas verdes, incluidas las de PostgreSQL real y el relay.
- **Evidencia:** `marketplace-core` (`ordering`, `shared/idempotency`, `shared/outbox`); `docs/03` §5.1; `docs/05` §2, §3; `docs/06` WF-26, WF-29, WF-30.
- **Si preguntan «¿exactly-once?»:** «No. Garantizo entrega al menos una vez y efecto una sola vez con consumidor idempotente. Prometer exactly-once sería mentir.»
- **Cierre:** «La garantía no está en el broker: está en la transacción local y en la clave.»

### Historia 4 — Aislamiento multi-tenant probado en negativo

- **Competencia:** seguridad; diseño de tenancy; pruebas negativas; cumplimiento.
- **Situación:** un marketplace con varios resellers comparte tablas; el fallo más grave es que un tenant lea o escriba datos de otro.
- **Tarea:** que el aislamiento no dependa de que cada consulta «se acuerde» de filtrar.
- **Acción:** puse `tenant_id` en todas las tablas de negocio; activé RLS con `ENABLE` y `FORCE` y una política por tenant basada en `current_setting('app.tenant_id')`; el tenant sale del token, nunca del cuerpo; la aplicación corre con un rol sin `BYPASSRLS`; escribí `TenantIsolationTest` para cada endpoint: sin contexto no hay filas, el tenant B no ve la orden de A y recibe `404`, la escritura cruzada se rechaza; añadí un filtro de prueba `X-Test-Tenant` solo para tests.
- **Resultado:** el aislamiento está probado en negativo, no solo en el camino feliz; un endpoint nuevo sin su prueba de aislamiento no pasa el DoD; las pruebas de RLS corren contra PostgreSQL real, no contra H2.
- **Evidencia:** `docs/03` §6; `docs/05` §7.1; `V2`, `V3`; `TenantIsolationTest`; `docs/06` WF-03, WF-04, WF-13.
- **Si preguntan «¿por qué no solo un filtro en el repositorio?»:** «Porque un filtro se olvida en una consulta nativa o en un reporte. RLS lo impone la base; el filtro del repositorio es defensa en profundidad.»
- **Cierre:** «El aislamiento no se afirma: se intenta romper en cada build.»

### Historia 5 — IA que recomienda pero no inventa

- **Competencia:** IA aplicada con gobierno; diseño de tools; evaluación; gestión de riesgo.
- **Situación:** un copiloto de ventas que «calcula» precios o inventa stock es un pasivo, no un diferenciador.
- **Tarea:** diseñar un copiloto útil para el reseller sin darle poder de decisión sobre el dominio.
- **Acción:** definí 11 tools con contrato: 9 de lectura del marketplace, `search_knowledge` sobre pgvector y `draft_quote`, que devuelve un borrador en memoria y no persiste; el tenant sale del token; el cliente HTTP solo permite `GET` sobre una allowlist; máximo 6 tools por turno, timeout de 2 s, salida validada con JSON Schema; el borrador se crea en el core con `X-Confirm-Draft` y confirmación humana; el RAG cita `documentId`, `page` y `version` y no responde precios; el golden set tiene 60 casos con gates bloqueantes (98 % de exactitud de tool, 100 % de precio y stock exactos, 95 % de citas válidas, 0 precios inventados) y 30 casos de red teaming.
- **Resultado:** un diseño donde la IA propone y explica y el dominio decide; el copiloto no puede crear, enviar ni aprobar nada; cualquier cifra sin tool rompe la evaluación.
- **Evidencia:** `docs/03` §7; `docs/05` §7.5; `docs/08_ai_copilot_y_mcp.md`; `docs/06` WF-44…WF-47.
- **Si preguntan «¿está implementado?»:** «No; está diseñado con paquetes, pruebas y gates definidos. Lo que sí está implementado es el contrato del core que el copiloto va a consumir.»
- **Cierre:** «La gobernanza no es un filtro de palabras: es no darle credenciales de escritura y medirle las alucinaciones.»

### Historia 6 — Renombrar un evento: cuando el código y el documento no coinciden

- **Competencia:** toma de decisiones con evidencia; consistencia de contrato; comunicación de cambios; propiedad del resultado.
- **Situación:** durante la auditoría encontré que `OrderService.create` emitía `OrderPlaced` al crear una orden en `DRAFT`, mientras `03` §5.1 decía que se escribía al confirmar; varios consumidores (ERP, Inventory, Billing) habrían reaccionado a una orden no confirmada.
- **Tarea:** resolver la contradicción sin romper la máquina de estados ni la demo.
- **Acción:** elegí el momento semánticamente correcto: al crear el `DRAFT` se emite `OrderDraftCreated`; al pasar a `PENDING_VALIDATION` en `submit` se emite `OrderPlaced`; al confirmar, `OrderConfirmed`. Cambié el servicio, la descripción OpenAPI, la prueba de API y la de PostgreSQL, y alineé `02`, `03`, `04` y `06`. Lo dejé como decisión D-01 del informe de auditoría.
- **Resultado:** un contrato coherente entre código y documentos, con 106 pruebas verdes después del cambio; los consumidores ya no ven órdenes en borrador como si estuvieran emitidas.
- **Evidencia:** `OrderService.java`; `OrderController.java`; `OrderApiTest`; `OrderPostgresTest`; `docs/06` WF-26; `outputs/auditoria_diseno_2026-12-24.md` D-01.
- **Si preguntan «¿no era más fácil cambiar el documento?»:** «Sí, y habría dejado a Inventory y Billing reaccionando a borradores. La pregunta no era qué documento era más barato de cambiar, sino qué significa «placed» para el negocio.»
- **Cierre:** «Cuando el código y el documento discrepan, uno de los dos está mal; casi siempre el contrato es el que manda.»

---

## 3. Historias de experiencia previa: plantilla para completar

En este workspace no hay registro de la experiencia previa de Manuela; por eso no se escriben hechos que puedan ser falsos. Se dejan tres plantillas con las preguntas que hay que responder con datos reales antes de usarlas:

| Plantilla | Situación que debe llenar | Métrica que debe tener |
|---|---|---|
| **Impacto en un equipo o producto** | Un proyecto donde su trabajo cambió un resultado de negocio o de usuario | Antes/después con un número real (tiempo, costo, error, adopción) |
| **Conflicto o stakeholder difícil** | Una decisión técnica que otro equipo o un líder no compartía | Qué se acordó y qué pasó después |
| **Incidente o deuda técnica** | Una caída, un defecto en producción o un refactor que había que priorizar | Tiempo de detección, impacto, acción y prevención |
| **Aprendizaje de un error** | Un error propio, no ajeno | Qué cambió en su forma de trabajar |

Para cada una, escribir en la misma estructura STAR de arriba y comprobar: ¿puedo nombrar el sistema y el resultado sin inventar? ¿tengo un número? ¿qué haría distinto?

---

## 4. Preguntas de descubrimiento para la entrevista

No son para demostrar que sabe; son para descubrir el terreno antes de proponer. Salen de `00` §12 y `03` §11.

| # | Pregunta | Qué escuchar |
|---|---|---|
| 1 | ¿Cuál es hoy el alcance real del Marketplace: CSP Store, marketplace Adobe, catálogo de hardware o una plataforma nueva? | Si es evolucionar o reemplazar; cuál es el sistema vigente |
| 2 | ¿Quién es el usuario primario: comprador del reseller, ejecutivo comercial, gerente de cuenta o cliente final? | Quién decide y quién sufre el flujo |
| 3 | ¿Cuáles son los sistemas de registro para partner, producto, precio, inventario, orden, factura y suscripción? | Dueños, interfaces, doble fuente de verdad |
| 4 | ¿Qué parte del proceso es portal de fabricante, correo, Excel o teléfono? | Dónde está el trabajo manual que se puede automatizar |
| 5 | ¿Dónde están los errores o reprocesos: precio, stock, crédito, facturación, aprovisionamiento o renovaciones? | El problema real que justifica el rol |
| 6 | ¿Qué significa éxito a 90 días y a 12 meses: adopción, tiempo de cotización, margen, GMV, renovaciones, trabajo manual? | Cómo se mide el cargo |
| 7 | ¿Qué restricciones de seguridad, datos, país, facturación electrónica y aprobación comercial aplican? | Límites duros del diseño |
| 8 | ¿Qué producto Progress se usa, quién es el dueño y existe interfaz o solo acceso a base de datos? | Si el legado se integra por API, réplica, archivo o base de datos |

Preguntas de profundización si la conversación se abre: volumetría (resellers, SKUs, órdenes/día, asientos); nivel de autonomía esperado del copiloto; equipo y capacidad; qué está fuera de alcance este año.

---

## 5. Preguntas frecuentes y qué historia usar

| Pregunta probable | Historia o recurso | Frase de anclaje |
|---|---|---|
| «Háblame de ti» | §1 Brief de posicionamiento | «Construí el repositorio y defiendo el criterio.» |
| «Cuéntame un proyecto difícil» | Historia 1 o 2 | «Convertí ambigüedad en 59 paquetes verificables.» |
| «¿Cómo aseguras que no se duplican órdenes?» | Historia 3 | «No prometo exactly-once; garantizo idempotencia y outbox.» |
| «¿Cómo manejas multi-tenant?» | Historia 4 | «RLS y prueba negativa en cada endpoint.» |
| «¿Qué opinas de usar IA en el marketplace?» | Historia 5 | «La IA propone y explica; el dominio decide.» |
| «¿Cómo corriges un error de diseño?» | Historia 6 | «Cuando el código y el documento discrepan, manda el contrato.» |
| «¿Qué harías en los primeros 90 días?» | `07_plan_90_dias.md` | «Cuatro tramos, hitos al día 30, 60 y 90, y un orden de sacrificio.» |
| «¿Qué preguntas tendrías?» | §4 | «Ocho preguntas; empiezo por el alcance real y los sistemas de registro.» |
| «¿Has usado Kafka/Progress?» | `09_integraciones_y_progress.md` | «Conozco el patrón —outbox, DLQ, idempotencia— y sé preguntar qué interfaz hay antes de elegir cómo integrarme.» |

---

## 6. Cómo ensayar

1. **90 segundos por historia.** Si no cabe, falta un dato o sobra contexto. Grabar y escuchar.
2. **Sin diapositivas.** La evidencia se nombra de memoria: archivo, prueba, número.
3. **Una sola cifra por historia.** 59 paquetes (51 WF + 8 FE); 106 pruebas; 12 hallazgos; 12 estados; 60 casos del golden set.
4. **Preparar tres «no sé»:** Progress/OpenEdge, sistemas internos de Nexsys, datos de experiencia previa que no estén verificados. La respuesta correcta es «no lo sé; lo pregunto en el descubrimiento».
5. **Evitar:** «lideré un marketplace» si no es cierto; «usamos microservicios» sin trade-off; «exactly-once»; cualquier precio o cifra inventada en la explicación del copiloto.

---

## 7. Lista de verificación antes de la entrevista

- [ ] Brief de 2 minutos ensayado en voz alta y cronometrado.
- [ ] Las seis historias en una tarjeta cada una (situación, acción, resultado, evidencia).
- [ ] Las tres plantillas de experiencia previa completadas con hechos y métricas reales.
- [ ] Ocho preguntas de descubrimiento memorizadas en orden de prioridad.
- [ ] Tres «no sé» preparados.
- [ ] Repositorio limpio y demo probada: `mvn -o verify` y `POST /api/v1/orders` con `Idempotency-Key`.
