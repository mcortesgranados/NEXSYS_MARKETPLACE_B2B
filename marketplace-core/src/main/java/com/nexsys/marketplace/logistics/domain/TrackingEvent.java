package com.nexsys.marketplace.logistics.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Evento de tracking de un envio (append-only): codigo, descripcion, instante y fuente del dato. */
@Entity
@Table(name = "tracking_event")
public class TrackingEvent {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "shipment_id", nullable = false, updatable = false)
    private Shipment shipment;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(nullable = false, length = 40, updatable = false)
    private String code;

    @Column(length = 300, updatable = false)
    private String description;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    @Column(length = 40, updatable = false)
    private String source;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected TrackingEvent() {
        // Requerido por JPA.
    }

    private TrackingEvent(Shipment shipment, String code, String description, Instant occurredAt, String source,
                          Instant now) {
        this.id = UUID.randomUUID();
        this.shipment = shipment;
        this.tenantId = shipment.getTenantId();
        this.code = Objects.requireNonNull(code, "code");
        this.description = description;
        this.occurredAt = Objects.requireNonNull(occurredAt, "occurredAt");
        this.source = source;
        this.createdAt = now;
    }

    static TrackingEvent of(Shipment shipment, String code, String description, Instant occurredAt, String source,
                            Instant now) {
        return new TrackingEvent(shipment, code, description, occurredAt, source, now);
    }

    public UUID getId() {
        return id;
    }

    public String getCode() {
        return code;
    }

    public String getDescription() {
        return description;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }

    public String getSource() {
        return source;
    }
}
