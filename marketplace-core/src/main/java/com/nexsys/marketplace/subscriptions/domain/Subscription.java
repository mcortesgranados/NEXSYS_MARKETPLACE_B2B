package com.nexsys.marketplace.subscriptions.domain;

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
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/**
 * Agregado {@code Subscription} (WF-34, WF-35, WF-37): contrato de suscripcion de un SKU con asientos y
 * plazo. Nace en {@code DRAFT} y al pedir aprovisionamiento pasa a {@code PROVISIONING}; solo la llegada
 * del entitlement con asientos iguales la deja {@code ACTIVE}. El precio congelado es
 * {@code unitPrice} por asiento y por mes.
 */
@Entity
@Table(name = "subscription")
public class Subscription {

    /** Intentos de aprovisionamiento antes de quedar en {@code PROVISIONING_FAILED} (WF-37). */
    public static final int MAX_PROVISIONING_ATTEMPTS = 5;
    /** Backoff entre intentos, en segundos: 1 s, 5 s, 30 s, 2 min, 10 min. */
    public static final int[] PROVISIONING_BACKOFF_SECONDS = {1, 5, 30, 120, 600};
    /** Dias antes del fin de la vigencia en que todavia se puede cancelar (WF-35). */
    public static final int CANCELLATION_WINDOW_DAYS = 30;

    private static final int SCALE = 4;

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "partner_id", nullable = false, updatable = false)
    private UUID partnerId;

    @Column(name = "end_customer_id", updatable = false)
    private UUID endCustomerId;

    @Column(name = "sku_id", nullable = false, updatable = false)
    private UUID skuId;

    @Column(nullable = false)
    private int quantity;

    @Column(name = "term_months", nullable = false, updatable = false)
    private int termMonths;

    @Column(name = "start_date", nullable = false, updatable = false)
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    @Column(name = "auto_renew", nullable = false)
    private boolean autoRenew;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private SubscriptionStatus status;

    @Column(name = "status_reason", length = 500)
    private String statusReason;

    @Column(name = "manufacturer_subscription_id", length = 120)
    private String manufacturerSubscriptionId;

    @Column(name = "price_calculation_id", updatable = false)
    private UUID priceCalculationId;

    @Column(nullable = false, length = 3, updatable = false)
    private String currency;

    @Column(name = "unit_price", nullable = false, precision = 19, scale = 4, updatable = false)
    private BigDecimal unitPrice;

    @Column(name = "provisioning_attempts", nullable = false)
    private int provisioningAttempts;

    @Column(name = "last_provisioning_error", length = 500)
    private String lastProvisioningError;

    @Column(name = "next_provisioning_attempt_at")
    private Instant nextProvisioningAttemptAt;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancellation_reason", length = 500)
    private String cancellationReason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private long version;

    protected Subscription() {
    }

    private Subscription(UUID tenantId, UUID partnerId, UUID endCustomerId, UUID skuId, int quantity, int termMonths,
                         LocalDate startDate, boolean autoRenew, String currency, BigDecimal unitPrice,
                         UUID priceCalculationId, Instant now) {
        this.id = UUID.randomUUID();
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.partnerId = Objects.requireNonNull(partnerId, "partnerId");
        this.endCustomerId = endCustomerId;
        this.skuId = Objects.requireNonNull(skuId, "skuId");
        if (quantity <= 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La suscripcion debe tener al menos un asiento");
        }
        if (termMonths <= 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El plazo en meses debe ser positivo");
        }
        if (startDate == null) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La fecha de inicio es obligatoria");
        }
        if (currency == null || currency.trim().length() != 3) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La moneda debe ser un codigo ISO de 3 letras");
        }
        if (unitPrice == null || unitPrice.signum() < 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El precio unitario no puede ser negativo");
        }
        this.quantity = quantity;
        this.termMonths = termMonths;
        this.startDate = startDate;
        this.endDate = startDate.plusMonths(termMonths);
        this.autoRenew = autoRenew;
        this.currency = currency.trim().toUpperCase(java.util.Locale.ROOT);
        this.unitPrice = unitPrice.setScale(SCALE, RoundingMode.HALF_UP);
        this.priceCalculationId = priceCalculationId;
        this.status = SubscriptionStatus.DRAFT;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public static Subscription create(UUID tenantId, UUID partnerId, UUID endCustomerId, UUID skuId, int quantity,
                                      int termMonths, LocalDate startDate, boolean autoRenew, String currency,
                                      BigDecimal unitPrice, UUID priceCalculationId, Instant now) {
        return new Subscription(tenantId, partnerId, endCustomerId, skuId, quantity, termMonths, startDate, autoRenew,
                currency, unitPrice, priceCalculationId, now);
    }

    /** Importe del periodo completo: precio mensual por asiento x asientos x meses. */
    public BigDecimal termAmount() {
        return unitPrice.multiply(BigDecimal.valueOf(quantity)).multiply(BigDecimal.valueOf(termMonths))
                .setScale(SCALE, RoundingMode.HALF_UP);
    }

    /** DRAFT o reintento manual desde PROVISIONING_FAILED: pasa a PROVISIONING y reinicia los intentos. */
    public void startProvisioning(Instant now) {
        if (status != SubscriptionStatus.DRAFT && status != SubscriptionStatus.PROVISIONING_FAILED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Solo una suscripcion en DRAFT o PROVISIONING_FAILED puede aprovisionarse; estado actual: " + status);
        }
        this.status = SubscriptionStatus.PROVISIONING;
        this.provisioningAttempts = 0;
        this.lastProvisioningError = null;
        this.nextProvisioningAttemptAt = null;
        this.statusReason = null;
        touch(now);
    }

    /**
     * Registra un fallo del fabricante. Al quinto intento queda {@code PROVISIONING_FAILED} y sin
     * proximo intento; antes, programa el siguiente segun el backoff (1 s, 5 s, 30 s, 2 min, 10 min).
     *
     * @return {@code true} si la suscripcion quedo en {@code PROVISIONING_FAILED}
     */
    public boolean registerProvisioningFailure(String reason, Instant now) {
        if (status != SubscriptionStatus.PROVISIONING) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Solo una suscripcion en PROVISIONING registra fallos de aprovisionamiento; estado actual: " + status);
        }
        provisioningAttempts++;
        lastProvisioningError = truncate(reason);
        if (provisioningAttempts >= MAX_PROVISIONING_ATTEMPTS) {
            status = SubscriptionStatus.PROVISIONING_FAILED;
            statusReason = "PROVISIONING_FAILED";
            nextProvisioningAttemptAt = null;
            touch(now);
            return true;
        }
        int delaySeconds = PROVISIONING_BACKOFF_SECONDS[provisioningAttempts - 1];
        nextProvisioningAttemptAt = now.plusSeconds(delaySeconds);
        touch(now);
        return false;
    }

    /** El job de reintentos reclama la suscripcion: limpia la marca para no reemitir dos veces. */
    public void clearNextProvisioningAttempt(Instant now) {
        if (status == SubscriptionStatus.PROVISIONING) {
            nextProvisioningAttemptAt = null;
            touch(now);
        }
    }

    /** Guarda el id de suscripcion que devolvio el fabricante al recibir el entitlement (WF-37). */
    public void assignManufacturerSubscription(String manufacturerSubscriptionId, Instant now) {
        if (status != SubscriptionStatus.PROVISIONING) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Solo una suscripcion en PROVISIONING recibe id del fabricante; estado actual: " + status);
        }
        if (manufacturerSubscriptionId == null || manufacturerSubscriptionId.isBlank()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El id de suscripcion del fabricante es obligatorio");
        }
        this.manufacturerSubscriptionId = manufacturerSubscriptionId.trim();
        touch(now);
    }

    /** PROVISIONING -> ACTIVE cuando el entitlement llego con los mismos asientos (WF-35). */
    public void activate(Instant now) {
        if (status != SubscriptionStatus.PROVISIONING) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Solo una suscripcion en PROVISIONING puede activarse; estado actual: " + status);
        }
        if (manufacturerSubscriptionId == null || manufacturerSubscriptionId.isBlank()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED,
                    "La activacion exige el id de suscripcion del fabricante");
        }
        this.status = SubscriptionStatus.ACTIVE;
        this.statusReason = null;
        this.nextProvisioningAttemptAt = null;
        touch(now);
    }

    /** El fabricante revoco el entitlement: ACTIVE o PAST_DUE -> SUSPENDED con motivo (WF-35). */
    public void suspend(String reason, Instant now) {
        if (status != SubscriptionStatus.ACTIVE && status != SubscriptionStatus.PAST_DUE) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Solo una suscripcion ACTIVE o PAST_DUE puede suspenderse; estado actual: " + status);
        }
        this.status = SubscriptionStatus.SUSPENDED;
        this.statusReason = reason == null || reason.isBlank() ? "ENTITLEMENT_REVOKED" : truncate(reason);
        touch(now);
    }

    /** ACTIVE -> PAST_DUE por falta de pago. */
    public void markPastDue(String reason, Instant now) {
        if (status != SubscriptionStatus.ACTIVE) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Solo una suscripcion ACTIVE puede quedar en mora; estado actual: " + status);
        }
        this.status = SubscriptionStatus.PAST_DUE;
        this.statusReason = reason == null ? "PAYMENT_OVERDUE" : truncate(reason);
        touch(now);
    }

    /**
     * Cancela la suscripcion. Desde ACTIVE, PAST_DUE o SUSPENDED solo dentro de la ventana: la fecha de
     * hoy no puede pasar de {@code endDate - 30 dias}; fuera de ella responde 409 CANCELLATION_WINDOW_CLOSED.
     * Desde DRAFT, PROVISIONING o PROVISIONING_FAILED no hay ventana (es la cancelacion del aprovisionamiento).
     */
    public void cancel(LocalDate today, String reason, Instant now) {
        boolean inWindowScope = status == SubscriptionStatus.ACTIVE || status == SubscriptionStatus.PAST_DUE
                || status == SubscriptionStatus.SUSPENDED;
        if (status == SubscriptionStatus.CANCELLED || status == SubscriptionStatus.EXPIRED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "La suscripcion ya no se puede cancelar; estado actual: " + status);
        }
        if (inWindowScope && today != null && today.isAfter(endDate.minusDays(CANCELLATION_WINDOW_DAYS))) {
            throw new DomainException(ErrorCode.CANCELLATION_WINDOW_CLOSED,
                    "La ventana de cancelacion cierra " + CANCELLATION_WINDOW_DAYS + " dias antes del fin de la vigencia ("
                            + endDate.minusDays(CANCELLATION_WINDOW_DAYS) + ")");
        }
        this.status = SubscriptionStatus.CANCELLED;
        this.statusReason = "CANCELLED";
        this.cancelledAt = now;
        this.cancellationReason = reason == null || reason.isBlank() ? null : truncate(reason);
        this.nextProvisioningAttemptAt = null;
        touch(now);
    }

    /** Aplica un cambio de asientos: solo ACTIVE o PAST_DUE, cantidad resultante no negativa. */
    public void applySeatChange(int delta, LocalDate effectiveDate, Instant now) {
        if (status != SubscriptionStatus.ACTIVE && status != SubscriptionStatus.PAST_DUE) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "No se pueden cambiar asientos en estado " + status + "; solo ACTIVE o PAST_DUE");
        }
        if (delta == 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El delta de asientos no puede ser cero");
        }
        if (effectiveDate == null) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La fecha efectiva es obligatoria");
        }
        if (effectiveDate.isBefore(startDate) || effectiveDate.isAfter(endDate)) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED,
                    "La fecha efectiva debe estar dentro de la vigencia de la suscripcion");
        }
        int after = quantity + delta;
        if (after < 0) {
            throw new DomainException(ErrorCode.SEAT_QUANTITY_NEGATIVE,
                    "El cambio deja la cantidad de asientos en " + after + "; no puede ser negativa");
        }
        this.quantity = after;
        touch(now);
    }

    /** Renovacion completada: la vigencia se extiende desde el fin anterior por el mismo plazo. */
    public void extendForRenewal(Instant now) {
        if (status != SubscriptionStatus.ACTIVE) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Solo una suscripcion ACTIVE puede renovarse; estado actual: " + status);
        }
        this.endDate = this.endDate.plusMonths(termMonths);
        touch(now);
    }

    /** Importe no consumido desde {@code from} hasta el fin de la vigencia (base de la nota credito). */
    public BigDecimal unusedAmount(LocalDate from) {
        return SeatProration.unusedAmount(quantity, unitPrice, from, endDate);
    }

    private void touch(Instant now) {
        this.updatedAt = now;
    }

    private static String truncate(String value) {
        if (value == null) {
            return null;
        }
        return value.length() <= 500 ? value : value.substring(0, 500);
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

    public UUID getSkuId() {
        return skuId;
    }

    public int getQuantity() {
        return quantity;
    }

    public int getTermMonths() {
        return termMonths;
    }

    public LocalDate getStartDate() {
        return startDate;
    }

    public LocalDate getEndDate() {
        return endDate;
    }

    public boolean isAutoRenew() {
        return autoRenew;
    }

    public SubscriptionStatus getStatus() {
        return status;
    }

    public String getStatusReason() {
        return statusReason;
    }

    public String getManufacturerSubscriptionId() {
        return manufacturerSubscriptionId;
    }

    public UUID getPriceCalculationId() {
        return priceCalculationId;
    }

    public String getCurrency() {
        return currency;
    }

    public BigDecimal getUnitPrice() {
        return unitPrice;
    }

    public int getProvisioningAttempts() {
        return provisioningAttempts;
    }

    public String getLastProvisioningError() {
        return lastProvisioningError;
    }

    public Instant getNextProvisioningAttemptAt() {
        return nextProvisioningAttemptAt;
    }

    public Instant getCancelledAt() {
        return cancelledAt;
    }

    public String getCancellationReason() {
        return cancellationReason;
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
}
