package com.nexsys.marketplace.pricing.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Politica de descuento (WF-17, 05 §4.2 paso 4): tope maximo de descuento y umbral de aprobacion,
 * acotables por rol, partner y/o fabricante (nulo = aplica a cualquiera). {@code maxDiscountPercent} en
 * 0..100 y {@code approvalThresholdPercent} entre 0 y el tope.
 */
@Entity
@Table(name = "discount_policy")
public class DiscountPolicy {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(length = 32)
    private String role;

    @Column(name = "partner_id")
    private UUID partnerId;

    @Column(name = "manufacturer_id")
    private UUID manufacturerId;

    @Column(name = "max_discount_percent", nullable = false, precision = 9, scale = 4)
    private BigDecimal maxDiscountPercent;

    @Column(name = "approval_threshold_percent", nullable = false, precision = 9, scale = 4)
    private BigDecimal approvalThresholdPercent;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected DiscountPolicy() {
    }

    public static DiscountPolicy create(UUID tenantId, String role, UUID partnerId, UUID manufacturerId,
                                        BigDecimal maxDiscountPercent, BigDecimal approvalThresholdPercent) {
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(maxDiscountPercent, "maxDiscountPercent");
        Objects.requireNonNull(approvalThresholdPercent, "approvalThresholdPercent");
        if (maxDiscountPercent.signum() < 0 || maxDiscountPercent.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "maxDiscountPercent debe estar entre 0 y 100");
        }
        if (approvalThresholdPercent.signum() < 0 || approvalThresholdPercent.compareTo(maxDiscountPercent) > 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED,
                    "approvalThresholdPercent debe estar entre 0 y maxDiscountPercent");
        }
        DiscountPolicy policy = new DiscountPolicy();
        policy.id = UUID.randomUUID();
        policy.tenantId = tenantId;
        policy.role = role == null || role.isBlank() ? null : role.trim().toUpperCase(java.util.Locale.ROOT);
        policy.partnerId = partnerId;
        policy.manufacturerId = manufacturerId;
        policy.maxDiscountPercent = maxDiscountPercent.setScale(4, RoundingMode.HALF_UP);
        policy.approvalThresholdPercent = approvalThresholdPercent.setScale(4, RoundingMode.HALF_UP);
        policy.active = true;
        policy.createdAt = Instant.now();
        return policy;
    }

    /** {@code true} si la politica aplica al rol del actor, al partner y al fabricante indicados. */
    public boolean covers(java.util.Set<String> actorRoles, UUID partner, UUID manufacturer) {
        if (!active) {
            return false;
        }
        if (role != null && (actorRoles == null || actorRoles.stream().noneMatch(role::equalsIgnoreCase))) {
            return false;
        }
        if (partnerId != null && !partnerId.equals(partner)) {
            return false;
        }
        return manufacturerId == null || manufacturerId.equals(manufacturer);
    }

    public void deactivate() {
        this.active = false;
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public String getRole() {
        return role;
    }

    public UUID getPartnerId() {
        return partnerId;
    }

    public UUID getManufacturerId() {
        return manufacturerId;
    }

    public BigDecimal getMaxDiscountPercent() {
        return maxDiscountPercent;
    }

    public BigDecimal getApprovalThresholdPercent() {
        return approvalThresholdPercent;
    }

    public boolean isActive() {
        return active;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
