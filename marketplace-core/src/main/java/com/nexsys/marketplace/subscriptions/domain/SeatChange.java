package com.nexsys.marketplace.subscriptions.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/**
 * Cambio de asientos aplicado (WF-34). {@code seatChangeId} lo elige el cliente y es unico por
 * suscripcion: reintentar con el mismo id no duplica asiento, prorrateo ni documento.
 */
@Entity
@Table(name = "seat_change")
public class SeatChange {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "subscription_id", nullable = false, updatable = false)
    private UUID subscriptionId;

    @Column(name = "seat_change_id", nullable = false, updatable = false)
    private UUID seatChangeId;

    @Column(name = "effective_date", nullable = false, updatable = false)
    private LocalDate effectiveDate;

    @Column(nullable = false, updatable = false)
    private int delta;

    @Column(name = "quantity_before", nullable = false, updatable = false)
    private int quantityBefore;

    @Column(name = "quantity_after", nullable = false, updatable = false)
    private int quantityAfter;

    @Column(name = "proration_amount", nullable = false, precision = 19, scale = 4, updatable = false)
    private BigDecimal prorationAmount;

    @Column(nullable = false, length = 3, updatable = false)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private SeatChangeStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected SeatChange() {
    }

    private SeatChange(UUID tenantId, UUID subscriptionId, UUID seatChangeId, LocalDate effectiveDate, int delta,
                       int quantityBefore, int quantityAfter, BigDecimal prorationAmount, String currency, Instant now) {
        this.id = UUID.randomUUID();
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.subscriptionId = Objects.requireNonNull(subscriptionId, "subscriptionId");
        this.seatChangeId = Objects.requireNonNull(seatChangeId, "seatChangeId");
        this.effectiveDate = Objects.requireNonNull(effectiveDate, "effectiveDate");
        this.delta = delta;
        this.quantityBefore = quantityBefore;
        this.quantityAfter = quantityAfter;
        this.prorationAmount = prorationAmount.setScale(4, RoundingMode.HALF_UP);
        this.currency = Objects.requireNonNull(currency, "currency");
        this.status = SeatChangeStatus.APPLIED;
        this.createdAt = now;
    }

    public static SeatChange applied(UUID tenantId, UUID subscriptionId, UUID seatChangeId, LocalDate effectiveDate,
                                     int delta, int quantityBefore, int quantityAfter, BigDecimal prorationAmount,
                                     String currency, Instant now) {
        return new SeatChange(tenantId, subscriptionId, seatChangeId, effectiveDate, delta, quantityBefore,
                quantityAfter, prorationAmount, currency, now);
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

    public UUID getSeatChangeId() {
        return seatChangeId;
    }

    public LocalDate getEffectiveDate() {
        return effectiveDate;
    }

    public int getDelta() {
        return delta;
    }

    public int getQuantityBefore() {
        return quantityBefore;
    }

    public int getQuantityAfter() {
        return quantityAfter;
    }

    public BigDecimal getProrationAmount() {
        return prorationAmount;
    }

    public String getCurrency() {
        return currency;
    }

    public SeatChangeStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
