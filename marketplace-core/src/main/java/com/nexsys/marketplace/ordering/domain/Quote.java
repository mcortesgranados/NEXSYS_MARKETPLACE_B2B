package com.nexsys.marketplace.ordering.domain;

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
