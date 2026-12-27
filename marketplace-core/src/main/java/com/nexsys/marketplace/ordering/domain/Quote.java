package com.nexsys.marketplace.ordering.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Cotizacion de un partner (WF-23): numero por tenant, moneda, estado y version vigente. */
@Entity
@Table(name = "quote")
public class Quote {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(nullable = false, updatable = false)
    private int number;

    @Column(name = "partner_id", nullable = false, updatable = false)
    private UUID partnerId;

    @Column(name = "end_customer_id", updatable = false)
    private UUID endCustomerId;

    @Column(nullable = false, length = 3)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private QuoteStatus status;

    @Column(name = "current_version", nullable = false)
    private int currentVersion;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Version
    private long version;

    protected Quote() {
    }

    public static Quote create(UUID tenantId, int number, UUID partnerId, UUID endCustomerId, String currency,
                               UUID createdBy, Instant now) {
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(partnerId, "partnerId");
        if (currency == null || currency.trim().length() != 3) {
            throw new IllegalArgumentException("Moneda ISO-3 obligatoria");
        }
        Quote quote = new Quote();
        quote.id = UUID.randomUUID();
        quote.tenantId = tenantId;
        quote.number = number;
        quote.partnerId = partnerId;
        quote.endCustomerId = endCustomerId;
        quote.currency = currency.trim().toUpperCase(java.util.Locale.ROOT);
        quote.status = QuoteStatus.DRAFT;
        quote.currentVersion = 1;
        quote.createdBy = createdBy;
        quote.createdAt = now;
        return quote;
    }

    /** Registra una version nueva como vigente; el estado de la cotizacion lo mueve WF-24. */
    public void advanceTo(int versionNumber) {
        if (versionNumber <= currentVersion) {
            throw new IllegalArgumentException("La version nueva debe superar la vigente");
        }
        this.currentVersion = versionNumber;
    }


    /** DRAFT -> PENDING_APPROVAL (WF-24): la cotizacion espera decision de un aprobador. */
    public void requestApproval() {
        requireStatus(QuoteStatus.DRAFT, QuoteStatus.PENDING_APPROVAL);
    }

    /** PENDING_APPROVAL -> APPROVED. */
    public void approve() {
        requireStatus(QuoteStatus.PENDING_APPROVAL, QuoteStatus.APPROVED);
    }

    /** PENDING_APPROVAL -> REJECTED. */
    public void reject() {
        requireStatus(QuoteStatus.PENDING_APPROVAL, QuoteStatus.REJECTED);
    }

    /** APPROVED -> SENT (enviada al partner). */
    public void send() {
        requireStatus(QuoteStatus.APPROVED, QuoteStatus.SENT);
    }

    /** SENT -> ACCEPTED; si la vigencia ya paso es 409 QUOTE_EXPIRED y el estado no cambia. */
    public void accept(Instant validUntil, Instant now) {
        if (!(status == QuoteStatus.SENT && now.isBefore(validUntil))) {
            if (now.isBefore(validUntil)) {
                throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                        "Solo una cotizacion SENT se acepta; estado actual: " + status);
            }
            throw new DomainException(ErrorCode.QUOTE_EXPIRED, "La cotizacion esta vencida");
        }
        this.status = QuoteStatus.ACCEPTED;
    }

    /** ACCEPTED -> CONVERTED (lo invoca la orden en WF-25/WF-26). */
    public void markConverted() {
        requireStatus(QuoteStatus.ACCEPTED, QuoteStatus.CONVERTED);
    }

    /** CANCELLED desde DRAFT, PENDING_APPROVAL, APPROVED o SENT; nunca desde ACCEPTED o CONVERTED. */
    public void cancel() {
        if (status == QuoteStatus.ACCEPTED || status == QuoteStatus.CONVERTED || status == QuoteStatus.CANCELLED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Una cotizacion " + status + " no se cancela");
        }
        this.status = QuoteStatus.CANCELLED;
    }

    /** Job expire-quotes: vence si sigue viva y la vigencia ya paso; devuelve true solo la primera vez. */
    public boolean expireIfDue(Instant validUntil, Instant now) {
        if ((status == QuoteStatus.DRAFT || status == QuoteStatus.PENDING_APPROVAL
                || status == QuoteStatus.APPROVED || status == QuoteStatus.SENT) && !now.isBefore(validUntil)) {
            this.status = QuoteStatus.EXPIRED;
            return true;
        }
        return false;
    }

    private void requireStatus(QuoteStatus expected, QuoteStatus target) {
        if (status != expected) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Transicion invalida desde " + status + " a " + target);
        }
        this.status = target;
    }
    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public int getNumber() {
        return number;
    }

    public UUID getPartnerId() {
        return partnerId;
    }

    public UUID getEndCustomerId() {
        return endCustomerId;
    }

    public String getCurrency() {
        return currency;
    }

    public QuoteStatus getStatus() {
        return status;
    }

    public int getCurrentVersion() {
        return currentVersion;
    }

    public UUID getCreatedBy() {
        return createdBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
