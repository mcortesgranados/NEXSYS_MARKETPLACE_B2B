package com.nexsys.marketplace.ordering.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Orden de venta (agregado raiz de {@code ordering}, SM-02).
 *
 * <p>Maquina de estados: {@code DRAFT -> PENDING_VALIDATION -> CONFIRMED -> ALLOCATED ->
 * PARTIALLY_FULFILLED -> FULFILLED -> INVOICED -> CLOSED}; alternos {@code ON_HOLD}, {@code BACKORDER},
 * {@code CANCELLED} y {@code RETURNED}. Toda transicion deja una fila en {@link OrderStatusHistory} con
 * actor y motivo, y solo ocurre a traves de un metodo del agregado: una transicion ilegal lanza
 * {@code ILLEGAL_STATE_TRANSITION} sin tocar el estado.</p>
 *
 * <p>Los precios, la moneda y los totales quedan congelados al crear la orden y no se recalculan al
 * confirmar. El cupo de credito lo reserva {@code CreditService} sobre el libro {@code credit_account}
 * (WF-27) y la reserva de inventario el puerto {@link StockReservationPort} (E6), ambos dentro de la
 * transaccion de {@code confirm}; el agregado solo recibe el veredicto.</p>
 */
@Entity
@Table(name = "sales_order")
public class SalesOrder {

    /** Estados desde los que se puede cancelar: antes de haber cumplido nada. */
    private static final Set<SalesOrderStatus> CANCELLABLE = EnumSet.of(
            SalesOrderStatus.DRAFT,
            SalesOrderStatus.PENDING_VALIDATION,
            SalesOrderStatus.CONFIRMED,
            SalesOrderStatus.ALLOCATED,
            SalesOrderStatus.ON_HOLD,
            SalesOrderStatus.BACKORDER);

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "partner_id", nullable = false, updatable = false)
    private UUID partnerId;

    @Column(name = "end_customer_id", updatable = false)
    private UUID endCustomerId;

    @Column(name = "quote_id", updatable = false)
    private UUID quoteId;

    @Column(name = "quote_version_id", updatable = false)
    private UUID quoteVersionId;

    @Column(name = "customer_po_id", updatable = false)
    private UUID customerPoId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private SalesOrderStatus status;

    @Column(nullable = false, length = 3, updatable = false)
    private String currency;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal subtotal;

    @Column(name = "discount_total", nullable = false, precision = 19, scale = 4)
    private BigDecimal discountTotal;

    @Column(name = "tax_total", nullable = false, precision = 19, scale = 4)
    private BigDecimal taxTotal;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal total;

    @Enumerated(EnumType.STRING)
    @Column(name = "credit_status", nullable = false, length = 16)
    private CreditStatus creditStatus;

    @Column(name = "idempotency_key", length = 64, updatable = false)
    private String idempotencyKey;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private long version;

    @OneToMany(mappedBy = "salesOrder", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("lineNo ASC")
    private List<SalesOrderLine> lines = new ArrayList<>();

    @OneToMany(mappedBy = "salesOrder", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("occurredAt ASC")
    private List<OrderStatusHistory> history = new ArrayList<>();

    @OneToMany(mappedBy = "salesOrder", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<OrderFulfillment> fulfillments = new ArrayList<>();

    protected SalesOrder() {
        // Requerido por JPA.
    }

    private SalesOrder(UUID tenantId, UUID partnerId, UUID endCustomerId, UUID quoteId, UUID quoteVersionId,
                       UUID customerPoId, String currency, String idempotencyKey, List<OrderLineDraft> drafts,
                       UUID actorId) {
        this.id = UUID.randomUUID();
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.partnerId = Objects.requireNonNull(partnerId, "partnerId");
        this.endCustomerId = endCustomerId;
        this.quoteId = quoteId;
        this.quoteVersionId = quoteVersionId;
        this.customerPoId = customerPoId;
        this.currency = normalizeCurrency(currency);
        this.idempotencyKey = idempotencyKey;
        this.status = SalesOrderStatus.DRAFT;
        this.creditStatus = CreditStatus.PENDING;
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;

        if (drafts == null || drafts.isEmpty()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "Una orden debe tener al menos una linea");
        }
        int lineNo = 1;
        for (OrderLineDraft draft : drafts) {
            SalesOrderLine line = SalesOrderLine.create(lineNo++, Objects.requireNonNull(draft, "linea"));
            line.attachTo(this);
            this.lines.add(line);
        }
        this.subtotal = sum(SalesOrderLine::getGrossAmount);
        this.discountTotal = sum(SalesOrderLine::getDiscountAmount);
        this.taxTotal = sum(SalesOrderLine::getTaxAmount);
        this.total = subtotal.subtract(discountTotal).add(taxTotal).setScale(4, RoundingMode.HALF_UP);

        this.history.add(OrderStatusHistory.record(this, null, SalesOrderStatus.DRAFT, "Orden creada", actorId, createdAt));
    }

    /**
     * Crea una orden en {@code DRAFT} con precios congelados y la primera fila del historial.
     */
    public static SalesOrder create(UUID tenantId, UUID partnerId, UUID endCustomerId, UUID quoteId,
                                    UUID quoteVersionId, UUID customerPoId, String currency, String idempotencyKey,
                                    List<OrderLineDraft> drafts, UUID actorId) {
        return new SalesOrder(tenantId, partnerId, endCustomerId, quoteId, quoteVersionId, customerPoId,
                currency, idempotencyKey, drafts, actorId);
    }

    /** {@code DRAFT -> PENDING_VALIDATION}: una orden sin lineas no se envia a validacion. */
    public void submit(UUID actorId, String reason) {
        if (status != SalesOrderStatus.DRAFT) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Solo una orden en DRAFT puede enviarse a validacion; estado actual: " + status);
        }
        if (lines.isEmpty()) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Una orden sin lineas no puede confirmarse");
        }
        transition(SalesOrderStatus.PENDING_VALIDATION, reason == null ? "Envio a validacion" : reason, actorId);
    }

    /**
     * {@code PENDING_VALIDATION -> CONFIRMED}. Exige credito aprobado y, por cada linea abierta, una
     * reserva {@code HELD}/{@code CONFIRMED} (mapa linea -> reserva) o backorder autorizado.
     */
    public void confirm(boolean creditApproved, boolean backorderAuthorized, Map<UUID, UUID> reservationIdsByLine,
                        UUID actorId, String reason) {
        if (status != SalesOrderStatus.PENDING_VALIDATION) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Solo una orden en PENDING_VALIDATION puede confirmarse; estado actual: " + status);
        }
        if (lines.isEmpty()) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Una orden sin lineas no puede confirmarse");
        }
        if (!creditApproved) {
            throw new DomainException(ErrorCode.CREDIT_LIMIT_EXCEEDED,
                    "La orden excede el cupo de credito disponible del partner");
        }
        Map<UUID, UUID> reservations = reservationIdsByLine == null ? Map.of() : reservationIdsByLine;
        for (SalesOrderLine line : lines) {
            if (line.getStatus() != LineStatus.OPEN) {
                continue;
            }
            UUID reservationId = reservations.get(line.getId());
            if (reservationId != null) {
                line.reserve(reservationId, LineStatus.HELD);
            } else if (backorderAuthorized) {
                line.markBackorder();
            } else {
                throw new DomainException(ErrorCode.INSUFFICIENT_ATP,
                        "Sin disponibilidad para el SKU " + line.getSkuId() + " y no hay backorder autorizado");
            }
        }
        this.creditStatus = CreditStatus.APPROVED;
        transition(SalesOrderStatus.CONFIRMED, reason == null ? "Credito y reservas verificados" : reason, actorId);
    }

    /**
     * {@code CONFIRMED -> ALLOCATED}: crea un cumplimiento pendiente por cada linea con inventario
     * (las lineas en {@code BACKORDER} esperan a que llegue stock y se asignan cuando se resuelven).
     */
    public void allocate(UUID actorId, String reason) {
        if (status != SalesOrderStatus.CONFIRMED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Solo una orden en CONFIRMED puede asignarse; estado actual: " + status);
        }
        for (SalesOrderLine line : lines) {
            if (line.getStatus() == LineStatus.BACKORDER) {
                continue;
            }
            fulfillments.add(OrderFulfillment.pending(this, line.getId(), FulfillmentType.STOCK));
        }
        transition(SalesOrderStatus.ALLOCATED, reason == null ? "Asignacion de cumplimientos" : reason, actorId);
    }

    /**
     * Llega stock para una linea en {@code BACKORDER} (WF-28): la linea pasa a {@code HELD} con la
     * reserva que publico el inventario. Si la linea no esta en backorder o la orden no esta CONFIRMED,
     * no hace nada (el consumidor es idempotente). Devuelve true si aplico el cambio.
     */
    public boolean applyBackorderReservation(UUID orderLineId, UUID reservationId) {
        if (status != SalesOrderStatus.CONFIRMED) {
            return false;
        }
        for (SalesOrderLine line : lines) {
            if (line.getId().equals(orderLineId) && line.getStatus() == LineStatus.BACKORDER) {
                line.reserve(reservationId, LineStatus.HELD);
                return true;
            }
        }
        return false;
    }

    /** True si alguna linea sigue en {@code BACKORDER} esperando stock. */
    public boolean hasBackorders() {
        return lines.stream().anyMatch(line -> line.getStatus() == LineStatus.BACKORDER);
    }

    /**
     * {@code ALLOCATED | PARTIALLY_FULFILLED -> FULFILLED}: marca los cumplimientos como entregados.
     * Puente de E9 mientras WF-38 integra la entrega logistica; la factura solo se emite sobre una orden
     * cumplida.
     */
    public void markFulfilled(UUID actorId, String reason) {
        if (status != SalesOrderStatus.ALLOCATED && status != SalesOrderStatus.PARTIALLY_FULFILLED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Solo una orden ALLOCATED o PARTIALLY_FULFILLED puede cumplirse; estado actual: " + status);
        }
        if (lines.stream().anyMatch(line -> line.getStatus() == LineStatus.BACKORDER || line.getStatus() == LineStatus.OPEN)) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "La orden tiene lineas sin reserva o en backorder y no puede marcarse FULFILLED");
        }
        for (OrderFulfillment fulfillment : fulfillments) {
            fulfillment.markDelivered();
        }
        transition(SalesOrderStatus.FULFILLED, reason == null ? "Cumplimiento confirmado" : reason, actorId);
    }

    /**
     * Entrega logistica de un envio (WF-38, evento {@code ShipmentDelivered}): suma la cantidad
     * entregada a cada linea y mueve la orden. Si todas las lineas quedan completas pasa a
     * {@code FULFILLED} y marca los cumplimientos {@code DELIVERED}; si no, a
     * {@code PARTIALLY_FULFILLED} (la primera vez: una segunda entrega parcial no repite historia).
     *
     * <p>La guarda de que la entrega no exceda lo pedido vive en {@link SalesOrderLine#deliver(int)} y,
     * como ultima defensa, en el {@code CHECK} de {@code sales_order_line.delivered_quantity}. Una
     * orden que no esta {@code ALLOCATED} ni {@code PARTIALLY_FULFILLED} rechaza la entrega sin tocar
     * su estado.</p>
     */
    public void applyDelivery(Map<UUID, Integer> deliveredByLine, UUID actorId, String reason) {
        if (status != SalesOrderStatus.ALLOCATED && status != SalesOrderStatus.PARTIALLY_FULFILLED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Solo una orden ALLOCATED o PARTIALLY_FULFILLED admite entregas; estado actual: " + status);
        }
        if (deliveredByLine == null || deliveredByLine.isEmpty()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La entrega no trae lineas");
        }
        for (Map.Entry<UUID, Integer> entry : deliveredByLine.entrySet()) {
            SalesOrderLine line = lines.stream()
                    .filter(candidate -> candidate.getId().equals(entry.getKey()))
                    .findFirst()
                    .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND,
                            "Linea no encontrada en la orden: " + entry.getKey()));
            line.deliver(entry.getValue() == null ? 0 : entry.getValue());
        }
        boolean complete = lines.stream().allMatch(SalesOrderLine::isFullyDelivered);
        for (OrderFulfillment fulfillment : fulfillments) {
            SalesOrderLine line = lineById(fulfillment.getOrderLineId());
            if (complete || (line != null && line.isFullyDelivered())) {
                fulfillment.markDelivered();
            }
        }
        if (complete) {
            transition(SalesOrderStatus.FULFILLED, reason == null ? "Entrega logistica completa" : reason, actorId);
        } else if (status != SalesOrderStatus.PARTIALLY_FULFILLED) {
            transition(SalesOrderStatus.PARTIALLY_FULFILLED, reason == null ? "Entrega parcial" : reason, actorId);
        }
    }

    /**
     * {@code FULFILLED | PARTIALLY_FULFILLED | INVOICED | CLOSED -> RETURNED}: el cliente devolvio todo
     * lo entregado mediante RMA (WF-39). El llamador decide cuando la devolucion es total.
     */
    public void markReturned(UUID actorId, String reason) {
        if (status != SalesOrderStatus.FULFILLED && status != SalesOrderStatus.PARTIALLY_FULFILLED
                && status != SalesOrderStatus.INVOICED && status != SalesOrderStatus.CLOSED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Solo una orden cumplida o facturada puede pasar a RETURNED; estado actual: " + status);
        }
        transition(SalesOrderStatus.RETURNED, reason == null ? "Devolucion total por RMA" : reason, actorId);
    }

    private SalesOrderLine lineById(UUID orderLineId) {
        if (orderLineId == null) {
            return null;
        }
        return lines.stream().filter(line -> line.getId().equals(orderLineId)).findFirst().orElse(null);
    }

    /** {@code PENDING_VALIDATION -> ON_HOLD}: pausa manual de la validacion. */
    public void hold(UUID actorId, String reason) {
        if (status != SalesOrderStatus.PENDING_VALIDATION) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Solo una orden en PENDING_VALIDATION puede ponerse en espera; estado actual: " + status);
        }
        transition(SalesOrderStatus.ON_HOLD, reason == null ? "Orden en espera" : reason, actorId);
    }

    /** {@code ON_HOLD -> PENDING_VALIDATION}: reanuda la validacion. */
    public void resume(UUID actorId, String reason) {
        if (status != SalesOrderStatus.ON_HOLD) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Solo una orden en ON_HOLD puede reanudarse; estado actual: " + status);
        }
        transition(SalesOrderStatus.PENDING_VALIDATION, reason == null ? "Validacion reanudada" : reason, actorId);
    }

    /**
     * Cancela la orden desde un estado previo al cumplimiento. Libera cada reserva viva ({@code HELD} o
     * {@code CONFIRMED}) y devuelve el cupo consumido. Devuelve los identificadores de reserva
     * liberados para que la aplicacion los publique como {@code InventoryReleased}.
     */
    public List<UUID> cancel(UUID actorId, String reason) {
        if (!CANCELLABLE.contains(status)) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Una orden en " + status + " no puede cancelarse");
        }
        List<UUID> released = new ArrayList<>();
        for (SalesOrderLine line : lines) {
            if (line.getStatus() == LineStatus.HELD || line.getStatus() == LineStatus.CONFIRMED) {
                UUID reservationId = line.release();
                if (reservationId != null) {
                    released.add(reservationId);
                }
            }
        }
        if (creditStatus == CreditStatus.APPROVED) {
            this.creditStatus = CreditStatus.RELEASED;
        }
        transition(SalesOrderStatus.CANCELLED, reason == null ? "Orden cancelada" : reason, actorId);
        return List.copyOf(released);
    }

    private void transition(SalesOrderStatus target, String reason, UUID actorId) {
        Objects.requireNonNull(actorId, "actorId: toda transicion requiere actor");
        SalesOrderStatus from = this.status;
        this.status = target;
        Instant occurredAt = nextOccurredAt();
        this.updatedAt = occurredAt;
        this.history.add(OrderStatusHistory.record(this, from, target, truncate(reason), actorId, occurredAt));
    }

    /** Reloj monotono del agregado: dos transiciones seguidas nunca comparten instante. */
    private Instant nextOccurredAt() {
        Instant now = Instant.now();
        if (!history.isEmpty()) {
            Instant last = history.get(history.size() - 1).getOccurredAt();
            if (!now.isAfter(last)) {
                return last.plusNanos(1000);
            }
        }
        return now;
    }

    private static String truncate(String reason) {
        if (reason == null) {
            return null;
        }
        String trimmed = reason.trim();
        return trimmed.length() <= 500 ? trimmed : trimmed.substring(0, 500);
    }

    private BigDecimal sum(java.util.function.Function<SalesOrderLine, BigDecimal> extractor) {
        return lines.stream()
                .map(extractor)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(4, RoundingMode.HALF_UP);
    }

    private static String normalizeCurrency(String raw) {
        if (raw == null) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La moneda es obligatoria");
        }
        String value = raw.trim().toUpperCase(Locale.ROOT);
        if (!value.matches("^[A-Z]{3}$")) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La moneda debe tener 3 letras ISO 4217");
        }
        return value;
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public UUID getPartnerId() {
        return partnerId;
    }

    public UUID getEndCustomerId() {
        return endCustomerId;
    }

    public UUID getQuoteId() {
        return quoteId;
    }

    public UUID getQuoteVersionId() {
        return quoteVersionId;
    }

    public UUID getCustomerPoId() {
        return customerPoId;
    }

    public SalesOrderStatus getStatus() {
        return status;
    }

    public String getCurrency() {
        return currency;
    }

    public BigDecimal getSubtotal() {
        return subtotal;
    }

    public BigDecimal getDiscountTotal() {
        return discountTotal;
    }

    public BigDecimal getTaxTotal() {
        return taxTotal;
    }

    public BigDecimal getTotal() {
        return total;
    }

    public CreditStatus getCreditStatus() {
        return creditStatus;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public long getVersion() {
        return version;
    }

    public List<SalesOrderLine> getLines() {
        return Collections.unmodifiableList(lines);
    }

    public List<OrderStatusHistory> getHistory() {
        return Collections.unmodifiableList(history);
    }

    public List<OrderFulfillment> getFulfillments() {
        return Collections.unmodifiableList(fulfillments);
    }
}
