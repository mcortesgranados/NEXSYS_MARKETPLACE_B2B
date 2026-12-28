package com.nexsys.marketplace.shared.domain;

import java.time.Duration;

/**
 * Catalogo unico de errores de contrato del marketplace (WF-02).
 *
 * <p>Cada constante fija el codigo estable que viaja en el campo {@code code} del problema RFC 9457,
 * su estado HTTP, su titulo legible y, si aplica, el {@code Retry-After} en segundos.
 * La lista es semilla y abierta: un paquete que introduce una condicion nueva agrega aqui su constante
 * (con prueba) y no reutiliza un codigo existente con otro significado.</p>
 */
public enum ErrorCode {

    VALIDATION_FAILED(400, "Solicitud invalida", null),
    IDEMPOTENCY_KEY_REQUIRED(400, "Clave de idempotencia requerida", null),
    UNAUTHENTICATED(401, "No autenticado", null),
    FORBIDDEN(403, "Acceso denegado", null),
    NOT_AUTHORIZED(403, "Accion no autorizada", null),
    NOT_FOUND(404, "Recurso no encontrado", null),
    METHOD_NOT_ALLOWED(405, "Metodo no permitido", null),
    CONFLICT(409, "Conflicto con el estado actual", null),
    ILLEGAL_STATE_TRANSITION(409, "Transicion de estado no permitida", null),
    CONCURRENT_MODIFICATION(409, "Conflicto de concurrencia", Duration.ofSeconds(1)),
    INSUFFICIENT_ATP(409, "Disponibilidad insuficiente", null),
    CREDIT_LIMIT_EXCEEDED(409, "Cupo de credito excedido", null),
    IDEMPOTENCY_IN_PROGRESS(409, "Operacion en curso", Duration.ofSeconds(1)),
    CART_EXPIRED(409, "Carrito vencido", null),
    PRICE_EXPIRED(409, "El precio de la linea esta vencido", null),
    QUOTE_EXPIRED(409, "Cotizacion vencida", null),
    QUOTE_NOT_ACCEPTED(409, "La cotizacion no esta aceptada", null),
    PARTNER_BLOCKED(409, "El partner no puede confirmar ordenes", null),
    QUOTE_ALREADY_CONVERTED(409, "La version de cotizacion ya tiene una orden", null),
    TENANT_SUSPENDED(409, "Tenant suspendido", null),
    SUPPLIER_INACTIVE(409, "El proveedor esta inactivo", null),
    PRODUCT_WITHOUT_ACTIVE_SKU(409, "El producto no tiene SKU activos", null),
    ORDER_NOT_FULFILLED(409, "La orden no esta cumplida", null),
    ORDER_ALREADY_SHIPPED(409, "La orden ya fue despachada; usa un RMA", null),
    SERIAL_NOT_ASSIGNED(409, "Faltan seriales por asignar en el envio", null),
    INVOICE_ALREADY_EXISTS(409, "Ya existe una factura para este origen", null),
    PRECONDITION_FAILED(412, "Precondicion incumplida", null),
    UNSUPPORTED_MEDIA_TYPE(415, "Tipo de contenido no soportado", null),
    IDEMPOTENCY_KEY_REUSED(422, "Clave de idempotencia reutilizada", null),
    CREDIT_CURRENCY_MISMATCH(422, "Moneda distinta de la del cupo", null),
    OVERPAYMENT(422, "Pago superior al saldo", null),
    CREDIT_NOTE_EXCEEDS_BALANCE(422, "Nota credito superior al saldo de la factura", null),
    DISCOUNT_ABOVE_MAX(422, "Descuento por encima del maximo permitido", null),
    INVALID_CREDIT_LIMIT(422, "Limite de credito invalido", null),
    CATEGORY_CYCLE(422, "Categoria con ciclo de padre", null),
    BUNDLE_CYCLE(422, "Bundle con ciclo de componentes", null),
    SUBSCRIPTION_TERM_REQUIRED(422, "SKU de suscripcion sin plazo en meses", null),
    PRICE_NOT_FOUND(422, "Sin precio vigente para el SKU", null),
    FX_RATE_UNAVAILABLE(422, "Sin tasa de cambio vigente para la moneda", null),
    TAX_RATE_UNAVAILABLE(422, "Sin tasa de impuesto vigente para el pais y la categoria", null),
    INSUFFICIENT_STOCK(409, "Stock insuficiente para el movimiento", null),
    BACKORDER_NOT_ALLOWED(409, "El SKU no admite backorder", null),
    SEAT_QUANTITY_NEGATIVE(422, "Cantidad de asientos negativa", null),
    ENTITLEMENT_MISSING(409, "Falta el entitlement del fabricante", null),
    ENTITLEMENT_MISMATCH(409, "Los asientos del entitlement no coinciden", null),
    CANCELLATION_WINDOW_CLOSED(409, "Ventana de cancelacion cerrada", null),
    TOO_MANY_REQUESTS(429, "Demasiadas solicitudes", null),
    INTERNAL_ERROR(500, "Error interno", null);

    private final int httpStatus;
    private final String title;
    private final Duration retryAfter;

    ErrorCode(int httpStatus, String title, Duration retryAfter) {
        this.httpStatus = httpStatus;
        this.title = title;
        this.retryAfter = retryAfter;
    }

    /** Codigo estable que se publica en el contrato. */
    public String code() {
        return name();
    }

    public int httpStatus() {
        return httpStatus;
    }

    public String title() {
        return title;
    }

    /** Segundos de espera sugeridos, o {@code null} si el error no es reintentable de inmediato. */
    public Integer retryAfterSeconds() {
        return retryAfter == null ? null : (int) retryAfter.toSeconds();
    }

    public Duration retryAfter() {
        return retryAfter;
    }
}
