package com.nexsys.marketplace.subscriptions.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/**
 * Consumo de un compromiso por periodo (WF-36). Un contrato trienal registra una fila por mes; un
 * contrato de otro plazo registra una fila por termino. La clave unica {@code (subscription_id,
 * period_start)} hace idempotente el registro.
 */
@Entity
@Table(name = "commitment_consumption")
public class CommitmentConsumption {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "subscription_id", nullable = false, updatable = false)
    private UUID subscriptionId;

    @Column(name = "period_start", nullable = false, updatable = false)
    private LocalDate periodStart;

    @Column(name = "period_end", nullable = false, updatable = false)
    private LocalDate periodEnd;

    @Column(nullable = false, updatable = false)
    private int months;

    @Column(nullable = false, updatable = false)
    private int seats;

    @Column(nullable = false, precision = 19, scale = 4, updatable = false)
    private BigDecimal amount;

    @Column(nullable = false, length = 3, updatable = false)
    private String currency;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected CommitmentConsumption() {
    }

    public static CommitmentConsumption recorded(UUID tenantId, UUID subscriptionId, LocalDate periodStart,
                                                 LocalDate periodEnd, int months, int seats, BigDecimal amount,
                                                 String currency, Instant now) {
        CommitmentConsumption row = new CommitmentConsumption();
        row.id = UUID.randomUUID();
        row.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        row.subscriptionId = Objects.requireNonNull(subscriptionId, "subscriptionId");
        row.periodStart = Objects.requireNonNull(periodStart, "periodStart");
        row.periodEnd = Objects.requireNonNull(periodEnd, "periodEnd");
        row.months = months;
        row.seats = seats;
        row.amount = amount.setScale(4, RoundingMode.HALF_UP);
        row.currency = currency;
        row.createdAt = now;
        return row;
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

    public LocalDate getPeriodStart() {
        return periodStart;
    }

    public LocalDate getPeriodEnd() {
        return periodEnd;
    }

    public int getMonths() {
        return months;
    }

    public int getSeats() {
        return seats;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getCurrency() {
        return currency;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
