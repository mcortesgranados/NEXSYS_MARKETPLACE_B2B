package com.nexsys.marketplace.logistics.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Prueba de entrega (POD): quien recibio y cuando. La fecha de entrega y el nombre del receptor son
 * obligatorios (WF-38): sin ellos no hay entrega valida.
 */
@Entity
@Table(name = "proof_of_delivery")
public class ProofOfDelivery {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "shipment_id", nullable = false, updatable = false)
    private Shipment shipment;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "received_by", nullable = false, length = 160, updatable = false)
    private String receivedBy;

    @Column(name = "document_url", length = 500, updatable = false)
    private String documentUrl;

    @Column(name = "delivered_at", nullable = false, updatable = false)
    private Instant deliveredAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected ProofOfDelivery() {
        // Requerido por JPA.
    }

    private ProofOfDelivery(Shipment shipment, String receivedBy, String documentUrl, Instant deliveredAt,
                            Instant now) {
        if (receivedBy == null || receivedBy.isBlank()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El POD exige el nombre de quien recibio");
        }
        if (deliveredAt == null) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El POD exige la fecha de entrega");
        }
        this.id = UUID.randomUUID();
        this.shipment = shipment;
        this.tenantId = shipment.getTenantId();
        this.receivedBy = receivedBy.trim();
        this.documentUrl = documentUrl;
        this.deliveredAt = deliveredAt;
        this.createdAt = now;
    }

    static ProofOfDelivery of(Shipment shipment, String receivedBy, String documentUrl, Instant deliveredAt,
                              Instant now) {
        return new ProofOfDelivery(shipment, receivedBy, documentUrl, deliveredAt, now);
    }

    public UUID getId() {
        return id;
    }

    public String getReceivedBy() {
        return receivedBy;
    }

    public String getDocumentUrl() {
        return documentUrl;
    }

    public Instant getDeliveredAt() {
        return deliveredAt;
    }
}
