package com.nexsys.marketplace.pricing.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Solicitud de aprobacion de un descuento (WF-17): nace {@code PENDING} asociada a un
 * {@code PriceCalculation}; {@code approve} y {@code reject} solo desde {@code PENDING} (si no, {@code 409
 * ILLEGAL_STATE_TRANSITION}). Guarda el descuento pedido y el permitido por el tope efectivo.
 */
@Entity
@Table(name = "discount_approval")
public class DiscountApproval {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "price_calculation_id", nullable = false, updatable = false)
    private UUID priceCalculationId;

    @Column(name = "partner_id", nullable = false, updatable = false)
    private UUID partnerId;

    @Column(name = "sku_id", nullable = false, updatable = false)
    private UUID skuId;

    @Column(name = "requested_discount_percent", nullable = false, precision = 9, scale = 4)
    private BigDecimal requestedDiscountPercent;

    @Column(name = "allowed_discount_percent", nullable = false, precision = 9, scale = 4)
    private BigDecimal allowedDiscountPercent;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private ApprovalStatus status;

    @Column(name = "requested_by")
    private UUID requestedBy;

    @Column(name = "requested_at", nullable = false, updatable = false)
    private Instant requestedAt;

    @Column(name = "decided_by")
    private UUID decidedBy;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(length = 500)
    private String reason;

    @Version
    private long version;

    protected DiscountApproval() {
    }

    public static DiscountApproval request(UUID tenantId, UUID priceCalculationId, UUID partnerId, UUID skuId,
                                           BigDecimal requestedDiscountPercent, BigDecimal allowedDiscountPercent,
                                           UUID requestedBy, Instant now) {
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(priceCalculationId, "priceCalculationId");
        Objects.requireNonNull(partnerId, "partnerId");
        Objects.requireNonNull(skuId, "skuId");
        DiscountApproval approval = new DiscountApproval();
        approval.id = UUID.randomUUID();
        approval.tenantId = tenantId;
        approval.priceCalculationId = priceCalculationId;
        approval.partnerId = partnerId;
        approval.skuId = skuId;
        approval.requestedDiscountPercent = requestedDiscountPercent;
        approval.allowedDiscountPercent = allowedDiscountPercent;
        approval.status = ApprovalStatus.PENDING;
        approval.requestedBy = requestedBy;
        approval.requestedAt = now;
        return approval;
    }

    public void approve(UUID actorId, String note, Instant now) {
        decide(actorId, now);
        this.status = ApprovalStatus.APPROVED;
        this.reason = note == null || note.isBlank() ? null : note.trim();
    }

    public void reject(UUID actorId, String note, Instant now) {
        decide(actorId, now);
        this.status = ApprovalStatus.REJECTED;
        this.reason = note == null || note.isBlank() ? "Rechazado" : note.trim();
    }

    private void decide(UUID actorId, Instant now) {
        if (status != ApprovalStatus.PENDING) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "La solicitud de aprobacion ya fue decidida (" + status + ")");
        }
        this.decidedBy = Objects.requireNonNull(actorId, "actorId");
        this.decidedAt = Objects.requireNonNull(now, "now");
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public UUID getPriceCalculationId() {
        return priceCalculationId;
    }

    public UUID getPartnerId() {
        return partnerId;
    }

    public UUID getSkuId() {
        return skuId;
    }

    public BigDecimal getRequestedDiscountPercent() {
        return requestedDiscountPercent;
    }

    public BigDecimal getAllowedDiscountPercent() {
        return allowedDiscountPercent;
    }

    public ApprovalStatus getStatus() {
        return status;
    }

    public UUID getRequestedBy() {
        return requestedBy;
    }

    public Instant getRequestedAt() {
        return requestedAt;
    }

    public UUID getDecidedBy() {
        return decidedBy;
    }

    public Instant getDecidedAt() {
        return decidedAt;
    }

    public String getReason() {
        return reason;
    }
}
