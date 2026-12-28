package com.nexsys.marketplace.subscriptions.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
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
 * Renovacion de una suscripcion para una fecha de vencimiento (WF-36). Unica por
 * {@code (subscription_id, due_date)}: correr el job dos veces no crea dos renovaciones. Al completarse
 * el pago se marca {@code RENEWED}; un pago rechazado la deja {@code FAILED} y enseguida {@code LAPSED}
 * sin tocar la suscripcion.
 */
@Entity
@Table(name = "renewal")
public class Renewal {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "subscription_id", nullable = false, updatable = false)
    private UUID subscriptionId;

    @Column(name = "due_date", nullable = false, updatable = false)
    private LocalDate dueDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private RenewalStatus status;

    @Column(nullable = false, length = 3, updatable = false)
    private String currency;

    @Column(precision = 19, scale = 4)
    private BigDecimal amount;

    @Column(name = "price_calculation_id")
    private UUID priceCalculationId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    protected Renewal() {
    }

    private Renewal(UUID tenantId, UUID subscriptionId, LocalDate dueDate, String currency, Instant now) {
        this.id = UUID.randomUUID();
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.subscriptionId = Objects.requireNonNull(subscriptionId, "subscriptionId");
        this.dueDate = Objects.requireNonNull(dueDate, "dueDate");
        this.currency = Objects.requireNonNull(currency, "currency");
        this.status = RenewalStatus.SCHEDULED;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public static Renewal scheduled(UUID tenantId, UUID subscriptionId, LocalDate dueDate, String currency,
                                    Instant now) {
        return new Renewal(tenantId, subscriptionId, dueDate, currency, now);
    }

    /** SCHEDULED -> QUOTED con la cotizacion vigente de Pricing (importe del termino completo). */
    public void quote(UUID priceCalculationId, BigDecimal amount, Instant now) {
        if (status != RenewalStatus.SCHEDULED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Solo una renovacion SCHEDULED puede cotizarse; estado actual: " + status);
        }
        if (amount == null || amount.signum() < 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El importe de la renovacion no puede ser negativo");
        }
        this.priceCalculationId = priceCalculationId;
        this.amount = amount.setScale(4, RoundingMode.HALF_UP);
        this.status = RenewalStatus.QUOTED;
        this.updatedAt = now;
    }

    /** QUOTED -> PENDING_PAYMENT antes de pedir el cupo. */
    public void markPendingPayment(Instant now) {
        if (status != RenewalStatus.QUOTED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Solo una renovacion QUOTED puede pasar a pago pendiente; estado actual: " + status);
        }
        this.status = RenewalStatus.PENDING_PAYMENT;
        this.updatedAt = now;
    }

    /** PENDING_PAYMENT -> RENEWED con el pago aplicado. */
    public void complete(Instant now) {
        if (status != RenewalStatus.PENDING_PAYMENT) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Solo una renovacion PENDING_PAYMENT puede completarse; estado actual: " + status);
        }
        this.status = RenewalStatus.RENEWED;
        this.completedAt = now;
        this.updatedAt = now;
    }

    /** Pago rechazado: SCHEDULED, QUOTED o PENDING_PAYMENT -> FAILED. */
    public void fail(Instant now) {
        if (status != RenewalStatus.SCHEDULED && status != RenewalStatus.QUOTED && status != RenewalStatus.PENDING_PAYMENT) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "La renovacion no puede fallar en estado " + status);
        }
        this.status = RenewalStatus.FAILED;
        this.updatedAt = now;
    }

    /** FAILED -> LAPSED: la renovacion se pierde sin activar la suscripcion. */
    public void lapse(Instant now) {
        if (status != RenewalStatus.FAILED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Solo una renovacion FAILED puede quedar LAPSED; estado actual: " + status);
        }
        this.status = RenewalStatus.LAPSED;
        this.updatedAt = now;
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

    public LocalDate getDueDate() {
        return dueDate;
    }

    public RenewalStatus getStatus() {
        return status;
    }

    public String getCurrency() {
        return currency;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public UUID getPriceCalculationId() {
        return priceCalculationId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }
}
