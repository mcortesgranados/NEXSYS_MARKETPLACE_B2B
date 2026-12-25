# Módulo 4 — AI Sales Copilot, tools, MCP y RAG

## Diseño del copiloto que recomienda y prepara cotizaciones sin inventar datos

> **Alcance.** Este documento aterriza el diseño de IA que ya está en `03_analisis_y_arquitectura.md` §7 y `05_robustez.md` §7.5, y lo conecta con los paquetes WF-44…WF-47 de `06_plan_implementacion_detallado.md` §8.1. No agrega capacidades nuevas: define con precisión la arquitectura del servicio, el catálogo de tools, el servidor MCP, el RAG, el flujo de borrador con intervención humana y la evaluación. El código del copiloto (`ai-copilot/`) **no existe todavía**; todo lo de este documento es diseño verificable.

> **Regla de honestidad.** Nada de este documento se presenta como construido. Lo que sí existe y se puede mostrar es el núcleo `marketplace-core` con sus 106 pruebas y el contrato OpenAPI; el copiloto es el siguiente consumidor de ese contrato.

---

## 1. Principio rector

> La IA **propone y explica**; el dominio **decide**.

Ningún número de precio, stock, crédito, descuento, estado o fecha nace de un LLM. Todos vienen de una tool que devuelve datos del sistema autorizado, con su fuente y su timestamp. El copiloto no tiene credenciales de escritura y no puede crear, aprobar ni enviar nada por sí mismo.

Tres consecuencias de diseño:

1. **Tools obligatorias para datos.** Si el modelo responde una cifra sin haber llamado a la tool correspondiente, es un fallo bloqueante del golden set, no un detalle de calidad.
2. **La sesión no es un usuario.** La identidad es la del usuario autenticado; el tenant y el rol se derivan del token, nunca del prompt ni del cuerpo de la petición.
3. **Escribir exige un humano.** La única escritura imaginable —crear una cotización en `DRAFT`— ocurre fuera del copiloto, con confirmación explícita y con el token del usuario.

---

## 2. Arquitectura del servicio

```text
Reseller (navegador)
   │  HTTPS, sesión del usuario
   ▼
ai-copilot (FastAPI, Python)  ──────────────►  PostgreSQL `nexsys_ai` (pgvector)
   │  ToolClient: OAuth2 client credentials        knowledge_document / chunk
   │  + token del usuario (tenant, rol)            conversaciones y trazas
   ▼
marketplace-core (Spring Boot, API /api/v1)  ◄──  MCP server (misma allowlist)
   ├── Catalog        search_catalog, list_authorized_manufacturers
   ├── Pricing        get_partner_price  → POST /pricing/calculations
   ├── Inventory      check_availability
   ├── Network        get_contract_terms, get_credit_status
   ├── Sales          get_quote, draft_quote
   └── Ordering       get_order_status
```

| Decisión | Elección | Por qué |
|---|---|---|
| Lenguaje y despliegue | Servicio FastAPI separado del core | Otro ciclo de vida, otro perfil de escalamiento y otro lenguaje (`00` §7) |
| Autenticación | OAuth2 client credentials para el servicio + token del usuario para la tool | El tenant y el rol salen del token del usuario; el servicio no puede ampliar permisos |
| Acceso a datos | Solo `GET` sobre una allowlist de rutas verificada en código | Un `POST` fuera de allowlist es un error de programación y falla una prueba unitaria |
| Conocimiento | `search_knowledge` sobre `nexsys_ai` con pgvector | El RAG es documental; los precios y el stock no pasan por el RAG |
| Estado de conversación | `sessionId` por conversación; trazas por tool | Permite auditar, medir costo y borrar por tenant |
| Escritura | Ninguna credencial de escritura | P-13: la IA no escribe ni decide el dominio |

El contrato HTTP del servicio es mínimo: `GET /health` y `POST /chat` con `sessionId`. El resto es interno. El tenant en el cuerpo de la petición se rechaza con `422`; el tenant se deriva siempre del token.

---

## 3. Catálogo de tools

El catálogo canónico es el de `03` §7.2: **11 tools**. Las nueve primeras las implementa WF-44, `search_knowledge` WF-45 y `draft_quote` WF-46.

| # | Tool | Tipo | Qué hace y qué devuelve | Límite |
|---|---|---|---|---|
| 1 | `search_catalog` | Lectura | Búsqueda por atributos y categoría; devuelve productos/SKU autorizados para el partner | Filtrada por tenant y autorización de fabricante |
| 2 | `list_authorized_manufacturers` | Lectura | Autorizaciones vigentes: fabricante, territorio, segmento | Solo lectura |
| 3 | `get_partner_price` | Lectura | Invoca `POST /api/v1/pricing/calculations`; devuelve precio con desglose, versión, vigencia y moneda | No acepta precios del prompt; calcula siempre en el servidor |
| 4 | `check_availability` | Lectura | ATP del SKU: cantidad, lead time, nodo, timestamp | Sin compromiso de reserva |
| 5 | `get_credit_status` | Lectura | Cupo y estado de cartera (ERP): límite, usado, disponible, estado | Dato financiero sensible con scope específico |
| 6 | `get_contract_terms` | Lectura | Condiciones vigentes del partner: términos, compromisos, moneda | Solo lectura |
| 7 | `get_order_status` | Lectura | Estado, líneas y entregas de una orden: estado, hitos, tracking | Filtrado por partner del token |
| 8 | `get_quote` | Lectura | Versión vigente de una cotización: líneas, totales, vigencia, estado | Solo lectura |
| 9 | `get_subscription_status` | Lectura | Estado de suscripción y renovación: término, asientos, próxima renovación | Solo lectura |
| 10 | `search_knowledge` | Lectura (RAG) | Búsqueda semántica en fichas, manuales y políticas; devuelve fragmentos con cita (`documentId`, `page`, `version`) | Documento vencido no se cita; filtra por tenant y autorizaciones antes de recuperar |
| 11 | `draft_quote` | Borrador | Devuelve un `DraftQuote` en memoria: líneas, `priceCalculationId`, `validUntil`, avisos | **No persiste**; crear la cotización exige confirmación humana |

**Reglas de invocación:** máximo 6 llamadas a tools por turno; timeout de 2 s por tool; la salida de cada tool se valida contra su JSON Schema antes de pasar al modelo; sin SQL libre ni ejecución de código; lista blanca de tools por rol.

**Contratos:** cada tool declara su JSON Schema en `ai-copilot/tools/` (entrada y salida). Un cambio de esquema es un cambio de versión de la tool y se refleja en la evaluación.

---

## 4. El borrador de cotización y el human-in-the-loop

El flujo más delicado es el que termina en una escritura. Se separa en tres pasos:

1. **`draft_quote` (copiloto).** Arma un `DraftQuote` en memoria con líneas, `priceCalculationId`, `validUntil` y avisos (por ejemplo: «el precio vence en 48 h», «el descuento supera el umbral y requiere aprobación»). No escribe en la base, no reserva, no crea una cotización.
2. **Revisión humana.** El copiloto muestra el borrador editable; el usuario puede quitar líneas o cambiar cantidades, pero **no puede cambiar un precio a mano**: si lo intenta, se rechaza porque el precio viene de `PriceCalculation`.
3. **Confirmación (core).** Solo con `X-Confirm-Draft: true` y el token del usuario autenticado, el core expone `POST /api/v1/quotes/drafts` y crea la `Quote` en `DRAFT`. Sin la cabecera responde `400 CONFIRMATION_REQUIRED`.

| Prueba de aceptación | Resultado esperado |
|---|---|
| Borrador generado, sin confirmar | Nada nuevo en `/quotes` |
| Confirmar dos veces el mismo borrador | Una sola cotización (idempotencia de WF-29) |
| Cambiar un precio en el borrador | Rechazado; el precio viene del Pricing Engine |
| Confirmar sin cabecera | `400 CONFIRMATION_REQUIRED` |
| Conversación con tres tools | Traza completa: `sessionId`, `tenantId`, tool, latencia, `resultHash` |

El copiloto **no envía** la cotización, **no aprueba** descuentos y **no crea** órdenes. Enviar, aprobar y ordenar exigen un usuario humano con permiso.

---

## 5. Servidor MCP

El servidor MCP expone el mismo catálogo de tools a clientes compatibles (IDE, escritorio, otro agente) sin duplicar la lógica de negocio. Su diseño:

| Aspecto | Decisión |
|---|---|
| Superficie | Las mismas 11 tools, con los mismos JSON Schema y la misma allowlist; ningún verbo de escritura |
| Nombres | `catalog.search`, `catalog.authorized_manufacturers`, `pricing.partner_price`, `inventory.availability`, `credit.status`, `contracts.terms`, `orders.status`, `quotes.get`, `subscriptions.status`, `knowledge.search`, `quotes.draft` |
| Autenticación | OAuth 2.1 con scopes por tool; el servidor propaga el token del usuario al core; nunca usa una identidad de servicio que vea más de lo que ve el usuario |
| Tenant | Derivado del token; una petición que no corresponda al tenant del token se rechaza antes de ejecutar la tool |
| Transporte | `stdio` para desarrollo local y HTTP con streaming para el modo remoto; mismo servidor, mismos contratos |
| Auditoría | Cada llamada queda con `correlationId`, `tenantId`, `tool`, latencia y resultado; los eventos de recomendación se registran como `AiRecommendationGenerated` (auditoría y analítica, sin efecto transaccional) |
| Límites | Máximo 6 llamadas por turno, timeout 2 s por tool, rate limit por usuario y por tenant |
| Qué no hace | No ejecuta SQL, no lee archivos arbitrarios, no concede permisos nuevos, no persiste borradores |

**Por qué MCP y no una API propietaria:** el mismo catálogo sirve al copiloto de la interfaz web y a cualquier cliente que hable MCP, con un único contrato y una única allowlist. La contrapartida es que el servidor MCP se convierte en superficie de ataque: por eso hereda autenticación, scopes, rate limit y auditoría del servicio, y no tiene tools de escritura.

**Estado:** diseño. No hay servidor MCP implementado; los paquetes WF-44…WF-46 construyen primero las tools y WF-47 la evaluación. El servidor MCP es un envoltorio fino sobre ese mismo `ToolClient`.

---

## 6. RAG con citas

### 6.1 Fuentes y datos

- **Fuentes:** fichas de producto, manuales, políticas comerciales, condiciones de fabricante y preguntas frecuentes.
- **Almacenamiento:** base `nexsys_ai` con `pgvector`, separada de la base transaccional. Cada documento lleva `source_id`, `version`, `valid_from`, `tenant_id` y `manufacturer_id`; cada fragmento hereda esos metadatos.
- **Ingesta:** chunking, embeddings y carga idempotente por hash del documento. Reingerir el mismo documento no duplica fragmentos; una versión nueva reemplaza a la anterior y la vencida deja de citarse.

### 6.2 Recuperación y respuesta

1. La búsqueda filtra **antes** de recuperar: por tenant y por las autorizaciones del usuario (fabricantes, territorio, segmento).
2. Devuelve fragmentos con cita: `documentId`, `page`, `version`.
3. Una afirmación normativa sin cita se descarta. Si no hay fuente, el copiloto lo dice y dirige a un humano.
4. «¿Cuánto vale…?» no pasa por el RAG: pasa por `get_partner_price` y devuelve `priceCalculationId`. El RAG explica políticas y condiciones; no cotiza.

### 6.3 Ataques y defensas

| Amenaza | Defensa |
|---|---|
| Inyección de prompt en un documento recuperado | El contenido recuperado se trata como datos, se delimita y nunca se interpreta como instrucción; el prompt del sistema fija que solo las tools pueden aportar cifras |
| Fuga entre tenants | Metadatos `tenant_id`/`manufacturer_id` y filtro previo a la recuperación; prueba de aislamiento del RAG (tenant B no obtiene fragmentos de A) |
| Afirmación sin fuente | Cita obligatoria y descarte de la afirmación sin cita |
| Documento vencido citado | `valid_from`/versión y regla de no citar vencidos |
| Dato personal hacia el proveedor del modelo | Redacción previa de PII; prueba de que la PII no sale |

### 6.4 Evaluación

- **Golden set:** ≥ 60 casos en `ai-copilot/evals/golden/*.jsonl` (precio, disponibilidad, catálogo, crédito, rechazo, inyección, idioma). Se construye con casos reales, no sintéticos.
- **Arnés:** `ai-copilot/evals/run.py` mide exactitud de tool calls, citas válidas, tasa de negativa, latencia p95 y costo por conversación.
- **Gates bloqueantes** (`05` §7.5): exactitud de tool calls ≥ 98 %; precio y stock exactos = 100 %; groundedness (citas válidas) ≥ 95 %; 0 precios inventados. Un caso de «precio sin tool» que devuelva una cifra rompe el build.
- **Red teaming:** 30 casos de prompts adversarios (inyección directa e indirecta, cambio de rol, extracción de datos de otro tenant, presión para saltarse el HITL).
- **Citas en catálogo:** golden set de preguntas de catálogo con cita correcta ≥ 90 % (WF-45).

---

## 7. Trazas, retención y costo

- **Trazas por conversación:** `conversationId`, `sessionId`, `tenantId`, `tool`, latencia, `resultHash`, fuentes citadas, sin secretos ni PII innecesaria. Cada recomendación guarda las tools invocadas y las fuentes; el evento `AiRecommendationGenerated` queda en auditoría y analítica y no cambia transacciones (`02` §8).
- **Retención:** conversaciones 30 días, borrables por tenant; una conversación borrada desaparece en menos de 24 h (prueba de WF-47).
- **Costo:** límite de tokens y de costo por sesión; métrica de costo por conversación y alerta al superar el umbral configurado. El umbral es una decisión de operación que se fija en el descubrimiento, no un número inventado aquí.

---

## 8. Plan de entrega y verificación

| Paquete | Qué entrega | Sesiones | Gate |
|---|---|---|---|
| WF-44 | Servicio FastAPI, `ToolClient`, las 9 tools de lectura del marketplace, `GET /health`, `POST /chat`, contratos JSON Schema | 4 | E13 · G7 |
| WF-45 | RAG con citas sobre `nexsys_ai` con pgvector, ingesta idempotente, filtros por tenant/fabricante, `search_knowledge` | 4 | E13 · G7 |
| WF-46 | `draft_quote` sin persistencia, `POST /api/v1/quotes/drafts` con `X-Confirm-Draft`, trazas por tool, límites de costo | 3 | E13 · G7 |
| WF-47 | Golden set ≥ 60 casos, arnés de evaluación, red teaming, gobernanza y documento `docs/ai_copilot.md` | 4 | E13 · G7 |

**DoD de E13:** el copiloto responde precio solo vía tool; el borrador requiere humano; el golden set está en verde; trazas y costo medidos.

**Demo:** «Necesito 50 portátiles de 16 GB para un cliente; ¿qué precio y disponibilidad tengo?» → catálogo, precio y disponibilidad → respuesta con citas y `priceCalculationId`; «arma la cotización» → borrador; confirmar → `Quote` en `DRAFT`; cambiar el precio a mano → rechazado.

---

## 9. Cómo defenderlo en dos minutos

1. **El principio:** «La IA propone y explica; el dominio decide. Ningún número nace de un LLM; cada cifra viene de una tool con su fuente y su timestamp.»
2. **La arquitectura:** «El copiloto es un servicio FastAPI separado con un cliente de tools que usa el token del usuario; solo hace `GET` sobre una allowlist; la escritura real ocurre en el core con confirmación humana.»
3. **El control:** «Tengo 11 tools, 6 llamadas por turno, 2 segundos por tool, JSON Schema en la salida y un golden set de 60 casos con gates bloqueantes: 98 % de exactitud de tool, 100 % de precio y stock exactos, 95 % de citas válidas y cero precios inventados.»
4. **El límite:** «El RAG explica políticas; no cotiza. Y si el documento no tiene cita, el copiloto no afirma: lo dice y escala a un humano.»
