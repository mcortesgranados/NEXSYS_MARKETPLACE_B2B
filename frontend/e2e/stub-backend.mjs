/**
 * Backend simulado para los E2E del portal (FE-07).
 *
 * No sustituye al marketplace-core: es un doble de pruebas que habla el mismo contrato HTTP
 * (`/api/v1/...`), con la maquina de estados de la cotizacion, la orden y la factura, respuestas
 * `ProblemDetail` (RFC 9457) con `code` y `correlationId`, y tres endpoints de control bajo
 * `/api/v1/_e2e/*` para preparar escenarios de error. El token de acceso es opaco (base64 de la
 * identidad) y solo el stub lo interpreta.
 *
 * Uso: `node e2e/stub-backend.mjs` (puerto E2E_STUB_PORT o 4010).
 */

import http from "node:http";
import { randomUUID } from "node:crypto";

const PORT = Number(process.env.E2E_STUB_PORT ?? "4010");
const TENANT_ID = "11111111-1111-4111-8111-111111111111";
const PARTNER_ID = "22222222-2222-4222-8222-222222222222";
const SKU_ID = "33333333-3333-4333-8333-333333333333";
const SKU_CODE = "NXS-PORT-16";
const SKU_NAME = "Portatil 16 GB 512 GB";
const PRODUCT_NAME = "Portatil Nexsys Pro 14";
const UNIT_PRICE = "900.00";
const LIST_PRICE = "1000.00";
const DISCOUNT = "100.00";

const INVOICE_ROLES = new Set(["ADMIN", "SALES_MANAGER", "SALES", "FINANCE"]);
const APPROVER_ROLES = new Set(["ADMIN", "SALES_MANAGER"]);
const SENDER_ROLES = new Set(["ADMIN", "SALES_MANAGER", "SALES"]);
const SELLER_ROLES = new Set(["ADMIN", "SALES_MANAGER", "SALES", "RESELLER"]);

/** Estado en memoria del stub. Cada ejecucion de Playwright arranca limpia. */
const db = {
  carts: new Map(),
  quotes: new Map(),
  orders: new Map(),
  invoices: new Map(),
  idempotency: new Map(),
  quoteSequence: 1000,
  invoiceSequence: 0
};

function nowIso(offsetMs = 0) {
  return new Date(Date.now() + offsetMs).toISOString();
}

function money(value) {
  return Number(value).toFixed(2);
}

function correlation() {
  return randomUUID();
}

function send(res, status, body, headers = {}) {
  const payload = body === undefined ? "" : JSON.stringify(body);
  res.writeHead(status, {
    "content-type": "application/json",
    "x-correlation-id": correlation(),
    ...headers
  });
  res.end(payload);
}

function problem(res, status, code, title, detail) {
  const body = { type: "about:blank", title, status, code, detail, correlationId: correlation() };
  res.writeHead(status, { "content-type": "application/problem+json", "x-correlation-id": body.correlationId });
  res.end(JSON.stringify(body));
}

function readBody(req) {
  return new Promise((resolve) => {
    const chunks = [];
    req.on("data", (chunk) => chunks.push(chunk));
    req.on("end", () => {
      const raw = Buffer.concat(chunks).toString("utf8");
      if (!raw) {
        resolve(undefined);
        return;
      }
      try {
        resolve(JSON.parse(raw));
      } catch {
        resolve(undefined);
      }
    });
  });
}

/** Identidad derivada del token opaco emitido por `POST /api/v1/auth/local-token`. */
function identity(req) {
  const header = req.headers.authorization ?? "";
  if (!header.startsWith("Bearer ")) {
    return null;
  }
  try {
    const raw = header.slice(7);
    const decoded = JSON.parse(Buffer.from(raw.startsWith("stub.") ? raw.slice(5) : raw, "base64url").toString("utf8"));
    return { subject: decoded.sub, tenantId: decoded.tid, roles: decoded.roles ?? [] };
  } catch {
    return null;
  }
}

function requireRole(identityValue, allowed) {
  return identityValue.roles.some((role) => allowed.has(String(role).toUpperCase()));
}

function skuItem() {
  return {
    skuId: SKU_ID,
    skuCode: SKU_CODE,
    name: SKU_NAME,
    uom: "UN",
    licenseType: "PERPETUAL",
    termMonths: null,
    productId: "44444444-4444-4444-8444-444444444444",
    productName: PRODUCT_NAME,
    productType: "HARDWARE",
    catalogId: "55555555-5555-4555-8555-555555555555",
    manufacturerId: "66666666-6666-4666-8666-666666666666",
    categoryId: "77777777-7777-4777-8777-777777777777",
    categoryName: "Portatiles",
    attributes: { RAM: "16 GB", SSD: "512 GB" }
  };
}

function priceCalculation(body) {
  const quantity = Number(body.quantity ?? 1);
  const finalUnit = Number(UNIT_PRICE);
  const baseUnit = Number(LIST_PRICE);
  const discountUnit = Number(DISCOUNT);
  return {
    id: randomUUID(),
    partnerId: body.partnerId,
    skuId: body.skuId,
    quantity,
    termMonths: body.termMonths ?? null,
    currency: "COP",
    basePrice: money(baseUnit * quantity),
    discountTotal: money(discountUnit * quantity),
    finalPrice: money(finalUnit * quantity),
    priceListId: "88888888-8888-4888-8888-888888888888",
    priceListVersion: 1,
    inputsHash: "stub-inputs-hash",
    calculatedAt: nowIso(),
    asOf: nowIso(),
    validUntil: nowIso(24 * 60 * 60 * 1000),
    breakdown: [
      { step: 1, code: "BASE_PRICE", label: "Precio de lista", base: money(baseUnit), result: money(baseUnit), detail: "Lista del partner" },
      { step: 2, code: "VOLUME_DISCOUNT", label: "Descuento por volumen", base: money(baseUnit), rate: "0.1000", result: money(discountUnit), detail: "Tramo 1-9 unidades" },
      { step: 3, code: "CONTRACT_DISCOUNT", label: "Descuento de contrato", base: money(baseUnit), rate: "0.0000", result: "0.00", detail: "Sin contrato vigente" },
      { step: 4, code: "TIER_DISCOUNT", label: "Descuento por nivel", base: money(baseUnit), rate: "0.0000", result: "0.00", detail: "Nivel SILVER" },
      { step: 5, code: "PROMOTION", label: "Promocion", base: money(baseUnit), rate: "0.0000", result: "0.00", detail: "Sin promociones" },
      { step: 6, code: "ROUNDING", label: "Redondeo", base: money(finalUnit - discountUnit), result: "0.00", detail: "Redondeo al centavo" },
      { step: 7, code: "FINAL", label: "Precio final unitario", base: money(baseUnit), result: money(finalUnit), detail: "Precio aplicable a la linea" }
    ],
    requiresApproval: false,
    effectiveCapPercent: "0.1500",
    discountCapApplied: false,
    approvalId: null
  };
}

function cartView(cart) {
  return {
    id: cart.id,
    partnerId: cart.partnerId,
    endCustomerId: null,
    currency: cart.currency,
    status: cart.status,
    expiresAt: cart.expiresAt,
    lines: cart.lines
  };
}

function cartLine(skuId, quantity, termMonths) {
  return {
    id: randomUUID(),
    skuId,
    quantity,
    termMonths: termMonths ?? null,
    priceCalculationId: randomUUID(),
    unitPrice: UNIT_PRICE,
    finalPrice: money(Number(UNIT_PRICE) * quantity),
    priceValidUntil: nowIso(24 * 60 * 60 * 1000),
    status: "OK",
    repriced: false,
    availabilityAtp: 50
  };
}

function quoteVersion(quote, versionNumber) {
  const lines = quote.lines.map((line) => ({
    id: randomUUID(),
    skuId: line.skuId,
    quantity: line.quantity,
    termMonths: line.termMonths,
    unitPrice: UNIT_PRICE,
    discountPercent: "0.1000",
    discountAmount: money(Number(DISCOUNT) * line.quantity),
    taxRate: "0.0000",
    taxAmount: "0.00",
    total: money(Number(UNIT_PRICE) * line.quantity),
    priceCalculationId: line.priceCalculationId,
    priceValidUntil: line.priceValidUntil,
    availabilityAtp: line.availabilityAtp,
    availabilityObservedAt: nowIso()
  }));
  const subtotal = lines.reduce((sum, line) => sum + Number(line.unitPrice) * line.quantity, 0);
  const discountTotal = lines.reduce((sum, line) => sum + Number(line.discountAmount), 0);
  const total = lines.reduce((sum, line) => sum + Number(line.total), 0);
  return {
    id: quote.id,
    number: quote.number,
    partnerId: quote.partnerId,
    endCustomerId: null,
    currency: quote.currency,
    status: quote.status,
    currentVersion: quote.currentVersion,
    createdAt: quote.createdAt,
    versionId: randomUUID(),
    versionNumber,
    versionStatus: versionNumber === quote.currentVersion ? "CURRENT" : "SUPERSEDED",
    subtotal: money(subtotal),
    discountTotal: money(discountTotal),
    taxTotal: "0.00",
    total: money(total),
    validUntil: nowIso(24 * 60 * 60 * 1000),
    snapshotHash: `sha256:${quote.id.replace(/-/g, "")}${versionNumber}`,
    lines
  };
}

function quoteState(quote) {
  if (quote.transitions.length === 0) {
    quote.transitions.push({
      fromStatus: null,
      toStatus: "DRAFT",
      actorId: quote.actorId,
      reason: null,
      occurredAt: quote.createdAt
    });
  }
  return quoteVersion(quote, quote.currentVersion);
}

function transitionQuote(quote, toStatus, actorId, reason) {
  const from = quote.status;
  quote.status = toStatus;
  quote.transitions.push({ fromStatus: from, toStatus, actorId, reason: reason ?? null, occurredAt: nowIso() });
}

function orderView(order) {
  return {
    id: order.id,
    partnerId: order.partnerId,
    endCustomerId: null,
    quoteId: order.quoteId,
    quoteVersionId: order.quoteVersionId,
    customerPoId: null,
    status: order.status,
    currency: order.currency,
    subtotal: order.subtotal,
    discountTotal: order.discountTotal,
    taxTotal: order.taxTotal,
    total: order.total,
    creditStatus: order.creditStatus,
    idempotencyKey: order.idempotencyKey,
    version: order.version,
    createdAt: order.createdAt,
    updatedAt: order.updatedAt,
    lines: order.lines,
    history: order.history
  };
}

function invoiceView(invoice) {
  return { ...invoice, lines: invoice.lines, creditNotes: invoice.creditNotes, payments: invoice.payments };
}

function invoiceSummary(invoice) {
  return {
    id: invoice.id,
    invoiceNumber: invoice.invoiceNumber,
    status: invoice.status,
    partnerId: invoice.partnerId,
    currency: invoice.currency,
    total: invoice.total,
    outstandingAmount: invoice.outstandingAmount,
    issuedAt: invoice.issuedAt,
    dueAt: invoice.dueAt
  };
}

function issueInvoice(order) {
  db.invoiceSequence += 1;
  const invoice = {
    id: randomUUID(),
    partnerId: order.partnerId,
    sourceType: "ORDER",
    sourceId: order.id,
    orderId: order.id,
    invoiceNumber: `INV-2026-${String(db.invoiceSequence).padStart(6, "0")}`,
    status: "ISSUED",
    currency: order.currency,
    subtotal: order.subtotal,
    taxTotal: order.taxTotal,
    roundingTotal: 0,
    total: order.total,
    paidAmount: 0,
    creditedAmount: 0,
    outstandingAmount: order.total,
    fxRate: 1,
    fxRateDate: nowIso().slice(0, 10),
    fxSource: "BOOK",
    issuedAt: nowIso(),
    dueAt: nowIso(30 * 24 * 60 * 60 * 1000).slice(0, 10),
    externalRef: null,
    version: 0,
    lines: order.lines.map((line, index) => ({
      id: randomUUID(),
      lineNo: index + 1,
      orderLineId: line.id,
      description: `SKU ${line.skuId}`,
      quantity: line.quantity,
      unitPrice: line.unitPrice,
      netAmount: line.total,
      taxRate: 0,
      taxAmount: 0,
      roundingAdjustment: 0,
      total: line.total
    })),
    creditNotes: [],
    payments: []
  };
  db.invoices.set(invoice.id, invoice);
  return invoice;
}

function idempotent(res, key, fingerprint) {
  if (!key) {
    problem(res, 400, "IDEMPOTENCY_KEY_REQUIRED", "Falta Idempotency-Key", "El comando exige la cabecera Idempotency-Key");
    return true;
  }
  const seen = db.idempotency.get(key);
  if (seen) {
    if (seen.fingerprint !== fingerprint) {
      problem(res, 422, "IDEMPOTENCY_KEY_REUSED", "Clave de idempotencia reutilizada", "La clave ya se uso con otro cuerpo");
      return true;
    }
    res.setHeader("idempotency-replayed", "true");
    send(res, seen.status, seen.body);
    return true;
  }
  return false;
}

function remember(key, fingerprint, status, body) {
  db.idempotency.set(key, { fingerprint, status, body });
}

/** Cambia el estado de una orden registrando la transicion en el historial. */
function moveOrder(order, toStatus, reason) {
  order.history.push({ fromStatus: order.status, toStatus, reason: reason ?? null, actorId: null, occurredAt: nowIso() });
  order.status = toStatus;
  order.updatedAt = nowIso();
  order.version += 1;
}

async function handle(req, res, url) {
  const path = url.pathname.replace(/\/+$/u, "") || "/";
  const method = req.method ?? "GET";

  if (method === "GET" && path === "/health") {
    send(res, 200, { status: "UP" });
    return;
  }
  if (method === "POST" && path === "/api/v1/auth/local-token") {
    const body = (await readBody(req)) ?? {};
    const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/iu;
    if (typeof body.subject !== "string" || body.subject.length === 0 || !uuid.test(body.tenantId ?? "")) {
      problem(res, 400, "VALIDATION_FAILED", "Solicitud invalida", "subject y tenantId son obligatorios");
      return;
    }
    const roles = Array.isArray(body.roles) ? body.roles : [];
    const token = Buffer.from(JSON.stringify({ sub: body.subject, tid: body.tenantId, roles }), "utf8").toString("base64url");
    send(res, 201, { accessToken: `stub.${token}`, expiresInSeconds: 3600 });
    return;
  }

  // Todo lo demas bajo /api/v1 exige token (el BFF ya lo exige, pero el contrato tambien).
  if (!path.startsWith("/api/v1/")) {
    problem(res, 404, "NOT_FOUND", "Recurso no encontrado", path);
    return;
  }
  // Control de escenarios de error (solo pruebas): no exige token y va antes que el resto del API.
  if (path.startsWith("/api/v1/_e2e/")) {
    const parts = path.slice("/api/v1/_e2e/".length).split("/");
    const controlBody = method === "POST" ? await readBody(req) : undefined;
    if (method === "GET" && parts[0] === "state") {
      const quoteId = url.searchParams.get("quoteId");
      send(res, 200, {
        carts: db.carts.size,
        quotes: db.quotes.size,
        orders: quoteId
          ? [...db.orders.values()].filter((order) => order.quoteId === quoteId).length
          : db.orders.size,
        invoices: db.invoices.size
      });
      return;
    }
    if (method === "POST" && parts[0] === "orders" && parts[2] === "force-status") {
      const order = db.orders.get(parts[1]);
      if (!order) {
        problem(res, 404, "NOT_FOUND", "Orden no encontrada", parts[1]);
        return;
      }
      moveOrder(order, controlBody?.status, "Forzado por el stub de pruebas");
      send(res, 200, { ok: true, status: order.status });
      return;
    }
    if (method === "POST" && parts[0] === "quotes" && parts[2] === "bump-version") {
      const quote = db.quotes.get(parts[1]);
      if (!quote) {
        problem(res, 404, "NOT_FOUND", "Cotizacion no encontrada", parts[1]);
        return;
      }
      quote.currentVersion += 1;
      send(res, 200, { ok: true, versionNumber: quote.currentVersion });
      return;
    }
    problem(res, 404, "NOT_FOUND", "Control desconocido", path);
    return;
  }

  const who = identity(req);
  if (!who) {
    problem(res, 401, "UNAUTHENTICATED", "No autenticado", "Token ausente o ilegible");
    return;
  }
  const segments = path.slice("/api/v1/".length).split("/");
  const body = method === "GET" || method === "DELETE" ? undefined : await readBody(req);
  const idemKey = req.headers["idempotency-key"];
  const ifMatch = req.headers["if-match"];

  // --- /me -------------------------------------------------------------------------------------
  if (method === "GET" && path === "/api/v1/me") {
    send(res, 200, {
      userId: randomUUID(),
      tenantId: who.tenantId,
      subject: who.subject,
      email: `${who.subject}@demo.nexsys`,
      displayName: who.subject,
      status: "ACTIVE",
      roles: who.roles,
      permissions: []
    });
    return;
  }

  // --- catalogo y precio -----------------------------------------------------------------------
  if (method === "GET" && path === "/api/v1/catalog/search") {
    const q = (url.searchParams.get("q") ?? "").toLowerCase();
    const skuId = url.searchParams.get("skuId");
    const page = Number(url.searchParams.get("page") ?? "0");
    const size = Number(url.searchParams.get("size") ?? "20");
    let items = [skuItem()];
    if (skuId && skuId !== SKU_ID) {
      items = [];
    } else if (q && !`${SKU_NAME} ${PRODUCT_NAME} ${SKU_CODE}`.toLowerCase().includes(q)) {
      items = [];
    }
    send(res, 200, {
      items: items.slice(0, size),
      page,
      size,
      totalElements: items.length,
      totalPages: items.length === 0 ? 0 : 1,
      eligibleCount: items.length,
      facets: { RAM: { "16 GB": 1 } }
    });
    return;
  }
  if (method === "POST" && path === "/api/v1/pricing/calculations") {
    if (!body?.partnerId || !body?.skuId) {
      problem(res, 400, "VALIDATION_FAILED", "Solicitud invalida", "partnerId y skuId son obligatorios");
      return;
    }
    send(res, 200, priceCalculation(body));
    return;
  }

  // --- carrito ---------------------------------------------------------------------------------
  if (method === "POST" && path === "/api/v1/carts") {
    if (!body?.partnerId) {
      problem(res, 400, "VALIDATION_FAILED", "Solicitud invalida", "partnerId es obligatorio");
      return;
    }
    const cart = {
      id: randomUUID(),
      partnerId: body.partnerId,
      currency: body.currency ?? "COP",
      status: "OPEN",
      expiresAt: nowIso(30 * 60 * 1000),
      lines: []
    };
    db.carts.set(cart.id, cart);
    send(res, 201, cartView(cart));
    return;
  }
  if (segments[0] === "carts" && segments[1]) {
    const cart = db.carts.get(segments[1]);
    if (!cart) {
      problem(res, 404, "NOT_FOUND", "Carrito no encontrado", segments[1]);
      return;
    }
    if (method === "POST" && segments[2] === "lines" && segments.length === 3) {
      if (!body?.skuId) {
        problem(res, 400, "VALIDATION_FAILED", "Solicitud invalida", "skuId es obligatorio");
        return;
      }
      cart.lines.push(cartLine(body.skuId, Number(body.quantity ?? 1), body.termMonths));
      send(res, 200, cartView(cart));
      return;
    }
    if (method === "DELETE" && segments[2] === "lines" && segments[3]) {
      cart.lines = cart.lines.filter((line) => line.id !== segments[3]);
      send(res, 200, cartView(cart));
      return;
    }
    if (method === "POST" && segments[2] === "recalculate" && segments.length === 3) {
      send(res, 200, cartView(cart));
      return;
    }
  }

  // --- cotizaciones ----------------------------------------------------------------------------
  if (method === "POST" && path === "/api/v1/quotes") {
    const cart = db.carts.get(body?.cartId);
    if (!cart) {
      problem(res, 404, "NOT_FOUND", "Carrito no encontrado", String(body?.cartId));
      return;
    }
    if (cart.lines.length === 0) {
      problem(res, 409, "ILLEGAL_STATE_TRANSITION", "Carrito vacio", "No se cotiza un carrito sin lineas");
      return;
    }
    db.quoteSequence += 1;
    const quote = {
      id: randomUUID(),
      number: db.quoteSequence,
      partnerId: cart.partnerId,
      currency: cart.currency,
      status: "DRAFT",
      currentVersion: 1,
      createdAt: nowIso(),
      actorId: randomUUID(),
      lines: cart.lines.map((line) => ({ ...line })),
      transitions: []
    };
    db.quotes.set(quote.id, quote);
    const view = quoteState(quote);
    send(res, 201, view);
    return;
  }
  if (method === "GET" && path === "/api/v1/quotes") {
    const page = Number(url.searchParams.get("page") ?? "0");
    const size = Number(url.searchParams.get("size") ?? "20");
    const all = [...db.quotes.values()]
      .sort((a, b) => (a.createdAt < b.createdAt ? 1 : -1))
      .map((quote) => {
        const view = quoteVersion(quote, quote.currentVersion);
        return {
          id: quote.id,
          number: quote.number,
          partnerId: quote.partnerId,
          currency: quote.currency,
          status: quote.status,
          currentVersion: quote.currentVersion,
          total: view.total,
          validUntil: view.validUntil,
          createdAt: quote.createdAt
        };
      });
    send(res, 200, {
      items: all.slice(page * size, page * size + size),
      page,
      size,
      totalElements: all.length,
      totalPages: all.length === 0 ? 0 : Math.ceil(all.length / size)
    });
    return;
  }
  if (segments[0] === "quotes" && segments[1]) {
    const quote = db.quotes.get(segments[1]);
    if (!quote) {
      problem(res, 404, "NOT_FOUND", "Cotizacion no encontrada", segments[1]);
      return;
    }
    if (method === "GET" && segments.length === 2) {
      send(res, 200, quoteState(quote));
      return;
    }
    if (method === "GET" && segments[2] === "transitions") {
      send(res, 200, quote.transitions);
      return;
    }
    if (method === "GET" && segments[2] === "versions" && segments[3]) {
      send(res, 200, quoteVersion(quote, Number(segments[3])));
      return;
    }
    if (method === "POST" && segments[2] === "versions" && segments[4] === "convert") {
      const fingerprint = `convert:${quote.id}:${segments[3]}`;
      // La clave repetida se reproduce antes de mirar el estado (como el filtro de idempotencia del API):
      // el doble clic en "Crear orden" devuelve la misma orden y no un 409 por cotizacion ya convertida.
      if (idemKey && db.idempotency.has(idemKey)) {
        idempotent(res, idemKey, fingerprint, null);
        return;
      }
      if (quote.status !== "ACCEPTED") {
        problem(res, 409, "QUOTE_NOT_ACCEPTED", "Cotizacion no aceptada", `Estado actual ${quote.status}`);
        return;
      }
      if (idempotent(res, idemKey, fingerprint)) {
        return;
      }
      const view = quoteVersion(quote, quote.currentVersion);
      const order = {
        id: randomUUID(),
        partnerId: quote.partnerId,
        quoteId: quote.id,
        quoteVersionId: view.versionId,
        status: "PENDING_VALIDATION",
        currency: quote.currency,
        subtotal: Number(view.subtotal),
        discountTotal: Number(view.discountTotal),
        taxTotal: 0,
        total: Number(view.total),
        creditStatus: "RESERVED",
        idempotencyKey: String(idemKey),
        version: 0,
        createdAt: nowIso(),
        updatedAt: nowIso(),
        lines: view.lines.map((line, index) => ({
          id: randomUUID(),
          lineNo: index + 1,
          skuId: line.skuId,
          quantity: line.quantity,
          deliveredQuantity: 0,
          termMonths: line.termMonths,
          unitPrice: Number(line.unitPrice),
          discountAmount: Number(line.discountAmount),
          taxAmount: 0,
          total: Number(line.total),
          reservationId: null,
          status: "OPEN"
        })),
        history: [
          { fromStatus: null, toStatus: "PENDING_VALIDATION", reason: "Cotizacion aceptada", actorId: null, occurredAt: nowIso() }
        ]
      };
      db.orders.set(order.id, order);
      transitionQuote(quote, "CONVERTED", quote.actorId, null);
      const view2 = orderView(order);
      remember(idemKey, fingerprint, 201, view2);
      send(res, 201, view2);
      return;
    }
    if (method === "POST" && segments.length === 3) {
      const action = segments[2];
      // If-Match: el portal envia la version que tiene en pantalla; si no coincide, 412.
      if (ifMatch && ifMatch !== `"${quote.currentVersion}"`) {
        problem(res, 412, "PRECONDITION_FAILED", "La cotizacion cambio", "El If-Match no coincide con la version vigente");
        return;
      }
      const reason = body?.reason;
      switch (action) {
        case "request-approval":
          if (quote.status !== "DRAFT") {
            problem(res, 409, "ILLEGAL_STATE_TRANSITION", "Transicion ilegal", `DRAFT requerido, actual ${quote.status}`);
            return;
          }
          transitionQuote(quote, "PENDING_APPROVAL", quote.actorId, reason);
          send(res, 200, quoteVersion(quote, quote.currentVersion));
          return;
        case "approve":
        case "reject":
          if (!requireRole(who, APPROVER_ROLES)) {
            problem(res, 403, "NOT_AUTHORIZED", "Accion no autorizada", "Se requiere un aprobador");
            return;
          }
          if (quote.status !== "PENDING_APPROVAL") {
            problem(res, 409, "ILLEGAL_STATE_TRANSITION", "Transicion ilegal", `PENDING_APPROVAL requerido, actual ${quote.status}`);
            return;
          }
          transitionQuote(quote, action === "approve" ? "APPROVED" : "REJECTED", quote.actorId, reason);
          send(res, 200, quoteVersion(quote, quote.currentVersion));
          return;
        case "send":
          if (!requireRole(who, SENDER_ROLES)) {
            problem(res, 403, "NOT_AUTHORIZED", "Accion no autorizada", "El rol no puede enviar cotizaciones");
            return;
          }
          if (quote.status !== "APPROVED") {
            problem(res, 409, "ILLEGAL_STATE_TRANSITION", "Transicion ilegal", `APPROVED requerido, actual ${quote.status}`);
            return;
          }
          transitionQuote(quote, "SENT", quote.actorId, reason);
          send(res, 200, quoteVersion(quote, quote.currentVersion));
          return;
        case "accept":
          if (quote.status !== "SENT") {
            problem(res, 409, "ILLEGAL_STATE_TRANSITION", "Transicion ilegal", `SENT requerido, actual ${quote.status}`);
            return;
          }
          transitionQuote(quote, "ACCEPTED", quote.actorId, reason);
          send(res, 200, quoteVersion(quote, quote.currentVersion));
          return;
        case "cancel":
          if (!requireRole(who, SELLER_ROLES)) {
            problem(res, 403, "NOT_AUTHORIZED", "Accion no autorizada", "El rol no puede cancelar cotizaciones");
            return;
          }
          if (!["DRAFT", "PENDING_APPROVAL", "APPROVED", "SENT"].includes(quote.status)) {
            problem(res, 409, "ILLEGAL_STATE_TRANSITION", "Transicion ilegal", `No se cancela desde ${quote.status}`);
            return;
          }
          transitionQuote(quote, "CANCELLED", quote.actorId, reason);
          send(res, 200, quoteVersion(quote, quote.currentVersion));
          return;
        default:
          problem(res, 404, "NOT_FOUND", "Accion no encontrada", action);
          return;
      }
    }
  }

  // --- ordenes ---------------------------------------------------------------------------------
  if (method === "GET" && path === "/api/v1/orders") {
    const status = url.searchParams.get("status");
    const page = Number(url.searchParams.get("page") ?? "0");
    const size = Number(url.searchParams.get("size") ?? "20");
    const all = [...db.orders.values()]
      .filter((order) => !status || order.status === status)
      .sort((a, b) => (a.createdAt < b.createdAt ? 1 : -1))
      .map((order) => ({
        id: order.id,
        partnerId: order.partnerId,
        status: order.status,
        currency: order.currency,
        total: money(order.total),
        creditStatus: order.creditStatus,
        quoteId: order.quoteId,
        createdAt: order.createdAt
      }));
    send(res, 200, {
      items: all.slice(page * size, page * size + size),
      page,
      size,
      totalElements: all.length,
      totalPages: all.length === 0 ? 0 : Math.ceil(all.length / size)
    });
    return;
  }
  if (segments[0] === "orders" && segments[1] && segments.length === 2 && method === "GET") {
    const order = db.orders.get(segments[1]);
    if (!order) {
      problem(res, 404, "NOT_FOUND", "Orden no encontrada", segments[1]);
      return;
    }
    send(res, 200, orderView(order));
    return;
  }
  if (segments[0] === "orders" && segments[1] && segments[2] === "confirm" && method === "POST") {
    const order = db.orders.get(segments[1]);
    if (!order) {
      problem(res, 404, "NOT_FOUND", "Orden no encontrada", segments[1]);
      return;
    }
    if (order.status !== "PENDING_VALIDATION") {
      problem(res, 409, "ILLEGAL_STATE_TRANSITION", "La orden no se puede confirmar", `Estado actual ${order.status}`);
      return;
    }
    moveOrder(order, "CONFIRMED", "Confirmada desde el portal");
    issueInvoice(order);
    send(res, 200, orderView(order));
    return;
  }
  if (segments[0] === "orders" && segments[1] && segments[2] === "cancel" && method === "POST") {
    const order = db.orders.get(segments[1]);
    if (!order) {
      problem(res, 404, "NOT_FOUND", "Orden no encontrada", segments[1]);
      return;
    }
    if (!["PENDING_VALIDATION", "CONFIRMED"].includes(order.status)) {
      problem(res, 409, "ILLEGAL_STATE_TRANSITION", "La orden no se puede cancelar", `Estado actual ${order.status}`);
      return;
    }
    moveOrder(order, "CANCELLED", body?.reason ?? null);
    send(res, 200, orderView(order));
    return;
  }

  // --- facturas --------------------------------------------------------------------------------
  if (segments[0] === "invoices") {
    if (!requireRole(who, INVOICE_ROLES)) {
      problem(res, 403, "NOT_AUTHORIZED", "Accion no autorizada", "El rol no tiene invoice:read");
      return;
    }
    if (method === "GET" && segments.length === 1) {
      const status = url.searchParams.get("status");
      const all = [...db.invoices.values()]
        .filter((invoice) => !status || invoice.status === status)
        .sort((a, b) => (a.issuedAt < b.issuedAt ? 1 : -1))
        .map(invoiceSummary);
      send(res, 200, all);
      return;
    }
    if (segments[1]) {
      const invoice = db.invoices.get(segments[1]);
      if (!invoice) {
        problem(res, 404, "NOT_FOUND", "Factura no encontrada", segments[1]);
        return;
      }
      if (method === "GET" && segments.length === 2) {
        send(res, 200, invoiceView(invoice));
        return;
      }
      if (method === "POST" && segments[2] === "payments" && segments.length === 3) {
        if (idempotent(res, idemKey, `payment:${invoice.id}:${JSON.stringify(body ?? {})}`)) {
          return;
        }
        const amount = Number(body?.amount ?? 0);
        if (!body?.paymentReference || !(amount > 0)) {
          problem(res, 400, "VALIDATION_FAILED", "Solicitud invalida", "paymentReference y amount > 0 son obligatorios");
          return;
        }
        if (amount > invoice.outstandingAmount) {
          problem(res, 422, "OVERPAYMENT", "El pago supera el saldo", "Solicita un importe menor o igual al saldo");
          return;
        }
        invoice.payments.push({
          id: randomUUID(),
          paymentReference: body.paymentReference,
          amount,
          allocatedAt: nowIso()
        });
        invoice.paidAmount += amount;
        invoice.outstandingAmount -= amount;
        invoice.status = invoice.outstandingAmount === 0 ? "PAID" : "PARTIALLY_PAID";
        invoice.version += 1;
        const view = invoiceView(invoice);
        remember(idemKey, `payment:${invoice.id}:${JSON.stringify(body ?? {})}`, 200, view);
        send(res, 200, view);
        return;
      }
      if (method === "POST" && segments[2] === "credit-notes" && segments.length === 3) {
        const amount = Number(body?.amount ?? 0);
        if (!body?.reason || !(amount > 0)) {
          problem(res, 400, "VALIDATION_FAILED", "Solicitud invalida", "reason y amount > 0 son obligatorios");
          return;
        }
        if (amount > invoice.outstandingAmount) {
          problem(res, 422, "CREDIT_NOTE_EXCEEDS_BALANCE", "La nota credito supera el saldo", "Solicita un importe menor o igual al saldo");
          return;
        }
        invoice.creditNotes.push({
          id: randomUUID(),
          reason: body.reason,
          amount,
          currency: invoice.currency,
          status: "ISSUED",
          issuedAt: nowIso()
        });
        invoice.creditedAmount += amount;
        invoice.outstandingAmount -= amount;
        invoice.status = invoice.outstandingAmount === 0 ? "CREDITED" : invoice.status;
        invoice.version += 1;
        send(res, 200, invoiceView(invoice));
        return;
      }
    }
  }

  problem(res, 404, "NOT_FOUND", "Recurso no encontrado", `${method} ${path}`);
}

const server = http.createServer((req, res) => {
  const url = new URL(req.url ?? "/", `http://127.0.0.1:${PORT}`);
  handle(req, res, url).catch((error) => {
    console.error("stub-backend error", error);
    problem(res, 500, "INTERNAL_ERROR", "Error inesperado del stub", String(error));
  });
});

server.listen(PORT, "127.0.0.1", () => {
  console.log(`[stub-backend] escuchando en http://127.0.0.1:${PORT} (tenant demo ${TENANT_ID})`);
});

export { TENANT_ID, PARTNER_ID, SKU_ID, UNIT_PRICE };
