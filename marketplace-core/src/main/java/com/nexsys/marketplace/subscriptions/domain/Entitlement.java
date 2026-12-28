package com.nexsys.marketplace.subscriptions.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Derecho que concede el fabricante (WF-35): {@code manufacturer_entitlement_id} unico por tenant,
 * {@code seats} que deben coincidir con {@code subscription.quantity} para activar (P-10) y estado propio.
 */
@Entity
@Table(name = "entitlement")
public class Entitlement {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "subscription_id", nullable = false, updatable = false)
    private UUID subscriptionId;

    @Column(name = "manufacturer_entitlement_id", nullable = false, length = 120, updatable = false)
    private String manufacturerEntitlementId;

    @Column(nullable = false)
    private int seats;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private EntitlementStatus status;

    @Column(name = "activated_at")
    private Instant activatedAt;

    @Column(name = "expires_at")
    private Instant expiresAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Entitlement() {
    }

    private Entitlement(UUID tenantId, UUID subscriptionId, String manufacturerEntitlementId, int seats,
                        Instant expiresAt, Instant now) {
        if (manufacturerEntitlementId == null || manufacturerEntitlementId.isBlank()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El entitlement exige el id del fabricante");
        }
        if (seats < 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "Los asientos del entitlement no pueden ser negativos");
        }
        this.id = UUID.randomUUID();
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.subscriptionId = Objects.requireNonNull(subscriptionId, "subscriptionId");
        this.manufacturerEntitlementId = manufacturerEntitlementId.trim();
        this.seats = seats;
        this.expiresAt = expiresAt;
        this.status = EntitlementStatus.RECEIVED;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public static Entitlement received(UUID tenantId, UUID subscriptionId, String manufacturerEntitlementId,
                                       int seats, Instant expiresAt, Instant now) {
        return new Entitlement(tenantId, subscriptionId, manufacturerEntitlementId, seats, expiresAt, now);
    }

    public void activate(Instant now) {
        if (status != EntitlementStatus.RECEIVED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Solo un entitlement RECEIVED puede activarse; estado actual: " + status);
        }
        this.status = EntitlementStatus.ACTIVE;
        this.activatedAt = now;
        this.updatedAt = now;
    }

    public void revoke(Instant now) {
        if (status == EntitlementStatus.REVOKED) {
            return;
        }
        this.status = EntitlementStatus.REVOKED;
        this.updatedAt = now;
    }

    public boolean matches(int expectedSeats) {
        return seats == expectedSeats;
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public UUID getSubscriptionId() {
        return subscriptionId;
    }

    public String getManufacturerEntitlementId() {
        return manufacturerEntitlementId;
    }

    public int getSeats() {
        return seats;
    }

    public EntitlementStatus getStatus() {
        return status;
    }

    public Instant getActivatedAt() {
        return activatedAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
