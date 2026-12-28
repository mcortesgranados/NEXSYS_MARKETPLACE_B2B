package com.nexsys.marketplace.logistics.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Envio (agregado raiz de {@code logistics}, SM-06): {@code CREATED -> PICKING -> SHIPPED -> IN_TRANSIT
 * -> DELIVERED}; alternos {@code FAILED}, {@code RETURNED} y {@code CANCELLED}. Cada transicion deja un
 * {@link TrackingEvent}; una transicion ilegal lanza {@code ILLEGAL_STATE_TRANSITION} sin cambiar estado.
 *
 * <p>Guardas: {@link #ship(Instant)} exige que todas las lineas tengan serial asignado
 * ({@code SERIAL_NOT_ASSIGNED}); la reserva {@code CONFIRMED} la verifica la capa de aplicacion contra
 * inventario justo antes de despachar. {@link #deliver} exige receptor y fecha (POD).</p>
 */
@Entity
@Table(name = "shipment")
public class Shipment {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "order_id", nullable = false, updatable = false)
    private UUID orderId;

    @Column(nullable = false, length = 120)
    private String carrier;

    @Column(name = "tracking_number", length = 120)
    private String trackingNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private ShipmentStatus status;

    @Column(name = "shipped_at")
    private Instant shippedAt;

    @Column(name = "delivered_at")
    private Instant deliveredAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private long version;

    @OneToMany(mappedBy = "shipment", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("lineNo ASC")
    private List<ShipmentLine> lines = new ArrayList<>();

    @OneToMany(mappedBy = "shipment", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("occurredAt ASC")
    private List<TrackingEvent> tracking = new ArrayList<>();

    @OneToOne(mappedBy = "shipment", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private ProofOfDelivery proofOfDelivery;

    protected Shipment() {
        // Requerido por JPA.
    }

    private Shipment(UUID tenantId, UUID orderId, String carrier, String trackingNumber, Instant now) {
        this.id = UUID.randomUUID();
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.orderId = Objects.requireNonNull(orderId, "orderId");
        this.carrier = requireCarrier(carrier);
        this.trackingNumber = normalizeTracking(trackingNumber);
        this.status = ShipmentStatus.CREATED;
        this.createdAt = now;
        this.updatedAt = now;
    }

    /** Crea el envio en {@code CREATED}; las lineas se agregan con {@link #addLine} antes de guardar. */
    public static Shipment created(UUID tenantId, UUID orderId, String carrier, String trackingNumber, Instant now) {
        return new Shipment(tenantId, orderId, carrier, trackingNumber, now);
    }

    /** Agrega una linea de envio; {@code serialId} es nulo solo para lineas a granel (sin serial). */
    public ShipmentLine addLine(UUID orderLineId, int quantity, UUID serialId) {
        if (status != ShipmentStatus.CREATED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Solo se agregan lineas a un envio en CREATED");
        }
        if (quantity <= 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La cantidad de la linea de envio debe ser positiva");
        }
        ShipmentLine line = ShipmentLine.of(this, lines.size() + 1, orderLineId, quantity, serialId);
        lines.add(line);
        return line;
    }

    /** {@code CREATED -> PICKING}: la bodega prepara el envio (la aplicacion confirma las reservas). */
    public void pick(Instant now) {
        requireStatus(ShipmentStatus.CREATED, "Solo un envio CREATED puede pasar a PICKING");
        transition(ShipmentStatus.PICKING, now);
        addTracking("PICKING", "Envio en preparacion", now, "SYSTEM");
    }

    /**
     * {@code PICKING -> SHIPPED}: exige que cada linea tenga serial asignado. La reserva {@code CONFIRMED}
     * la verifica {@code ShipmentService} antes de llamar aqui (necesita el puerto de inventario).
     */
    public void ship(Instant now) {
        requireStatus(ShipmentStatus.PICKING, "Solo un envio PICKING puede despacharse");
        if (lines.isEmpty()) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, "Un envio sin lineas no puede despacharse");
        }
        boolean missingSerial = lines.stream().anyMatch(line -> line.getSerialId() == null);
        if (missingSerial) {
            throw new DomainException(ErrorCode.SERIAL_NOT_ASSIGNED,
                    "El envio tiene lineas sin serial asignado; asigna los seriales antes de despachar");
        }
        this.shippedAt = now;
        transition(ShipmentStatus.SHIPPED, now);
        addTracking("SHIPPED", "Envio despachado con " + carrier, now, "SYSTEM");
    }

    /** {@code SHIPPED -> IN_TRANSIT}: el transportista reporta el envio en ruta. */
    public void markInTransit(Instant now, String description) {
        requireStatus(ShipmentStatus.SHIPPED, "Solo un envio SHIPPED puede pasar a IN_TRANSIT");
        transition(ShipmentStatus.IN_TRANSIT, now);
        addTracking("IN_TRANSIT", description == null || description.isBlank() ? "Envio en transito" : description,
                now, "SYSTEM");
    }

    /**
     * {@code IN_TRANSIT -> DELIVERED}: crea el POD (receptor y fecha obligatorios) y registra el evento.
     * No toca los seriales: lo hace {@code ShipmentService} con el repositorio de seriales.
     */
    public void deliver(String receivedBy, String documentUrl, Instant deliveredAt, Instant now) {
        requireStatus(ShipmentStatus.IN_TRANSIT, "Solo un envio IN_TRANSIT puede entregarse");
        if (receivedBy == null || receivedBy.isBlank()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El POD exige el nombre de quien recibio");
        }
        if (deliveredAt == null) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El POD exige la fecha de entrega");
        }
        this.proofOfDelivery = ProofOfDelivery.of(this, receivedBy, documentUrl, deliveredAt, now);
        this.deliveredAt = deliveredAt;
        transition(ShipmentStatus.DELIVERED, now);
        addTracking("DELIVERED", "Entrega confirmada; recibio " + receivedBy.trim(), deliveredAt, "SYSTEM");
    }

    /** {@code CREATED | PICKING -> CANCELLED}: se cancela antes de salir de bodega. */
    public void cancel(Instant now, String reason) {
        if (status != ShipmentStatus.CREATED && status != ShipmentStatus.PICKING) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Solo un envio CREATED o PICKING puede cancelarse; estado actual: " + status);
        }
        transition(ShipmentStatus.CANCELLED, now);
        addTracking("CANCELLED", reason == null || reason.isBlank() ? "Envio cancelado" : reason, now, "SYSTEM");
    }

    /** {@code SHIPPED | IN_TRANSIT -> FAILED}: novedad logistica; el reintento lo devuelve a IN_TRANSIT. */
    public void fail(Instant now, String reason) {
        if (status != ShipmentStatus.SHIPPED && status != ShipmentStatus.IN_TRANSIT) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Solo un envio SHIPPED o IN_TRANSIT puede fallar; estado actual: " + status);
        }
        transition(ShipmentStatus.FAILED, now);
        addTracking("FAILED", reason == null || reason.isBlank() ? "Novedad en la entrega" : reason, now, "SYSTEM");
    }

    /** {@code FAILED -> IN_TRANSIT}: reintento de entrega; el stock ya salio y no se vuelve a consumir. */
    public void retry(Instant now) {
        requireStatus(ShipmentStatus.FAILED, "Solo un envio FAILED puede reintentarse");
        transition(ShipmentStatus.IN_TRANSIT, now);
        addTracking("RETRY", "Reintento de entrega", now, "SYSTEM");
    }

    /** {@code DELIVERED -> RETURNED}: el cliente devuelve el envio completo (RMA). */
    public void markReturned(Instant now, String reason) {
        requireStatus(ShipmentStatus.DELIVERED, "Solo un envio DELIVERED puede devolverse");
        transition(ShipmentStatus.RETURNED, now);
        addTracking("RETURNED", reason == null || reason.isBlank() ? "Envio devuelto" : reason, now, "SYSTEM");
    }

    /** Registra un evento de tracking manual (p. ej. escaneo del transportista). */
    public void addTracking(String code, String description, Instant occurredAt, String source) {
        if (code == null || code.isBlank()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El codigo del evento de tracking es obligatorio");
        }
        Instant when = occurredAt == null ? updatedAt : occurredAt;
        tracking.add(TrackingEvent.of(this, code.trim(), description, when, source, Instant.now()));
    }

    private void requireStatus(ShipmentStatus expected, String message) {
        if (status != expected) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, message + "; estado actual: " + status);
        }
    }

    private void transition(ShipmentStatus target, Instant now) {
        this.status = target;
        this.updatedAt = now;
    }

    private static String requireCarrier(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El transportista es obligatorio");
        }
        String value = raw.trim();
        if (value.length() > 120) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El nombre del transportista supera 120 caracteres");
        }
        return value;
    }

    private static String normalizeTracking(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim();
        if (value.length() > 120) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El numero de guia supera 120 caracteres");
        }
        return value;
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public UUID getOrderId() {
        return orderId;
    }

    public String getCarrier() {
        return carrier;
    }

    public String getTrackingNumber() {
        return trackingNumber;
    }

    public ShipmentStatus getStatus() {
        return status;
    }

    public Instant getShippedAt() {
        return shippedAt;
    }

    public Instant getDeliveredAt() {
        return deliveredAt;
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

    public List<ShipmentLine> getLines() {
        return Collections.unmodifiableList(lines);
    }

    public List<TrackingEvent> getTracking() {
        return Collections.unmodifiableList(tracking);
    }

    public ProofOfDelivery getProofOfDelivery() {
        return proofOfDelivery;
    }
}
