package com.nexsys.marketplace.ordering.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Version de cotizacion inmutable (WF-23): sin setters de importes; el unico cambio permitido es
 * {@link #markSuperseded()} (la base lo refuerza con un trigger). El {@code snapshotHash} es SHA-256 del
 * contenido canonico (moneda, totales, vigencia y lineas ordenadas por SKU, plazo y calculo).
 */
@Entity
@Table(name = "quote_version")
public class QuoteVersion {

    public enum Status {
        ACTIVE,
        SUPERSEDED
    }

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "quote_id", nullable = false, updatable = false)
    private UUID quoteId;

    @Column(name = "version_number", nullable = false, updatable = false)
    private int versionNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Status status;

    @Column(nullable = false, precision = 19, scale = 4, updatable = false)
    private BigDecimal subtotal;

    @Column(name = "discount_total", nullable = false, precision = 19, scale = 4, updatable = false)
    private BigDecimal discountTotal;

    @Column(name = "tax_total", nullable = false, precision = 19, scale = 4, updatable = false)
    private BigDecimal taxTotal;

    @Column(nullable = false, precision = 19, scale = 4, updatable = false)
    private BigDecimal total;

    @Column(name = "valid_until", nullable = false, updatable = false)
    private Instant validUntil;

    @Column(name = "snapshot_hash", nullable = false, length = 64, updatable = false)
    private String snapshotHash;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected QuoteVersion() {
    }

    public static QuoteVersion issue(UUID id, UUID tenantId, UUID quoteId, int versionNumber, String currency,
                                     QuoteTotals totals, Instant validUntil, String snapshotHash, UUID createdBy,
                                     Instant now) {
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(quoteId, "quoteId");
        if (versionNumber <= 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "versionNumber debe ser positivo");
        }
        QuoteVersion version = new QuoteVersion();
        version.id = Objects.requireNonNull(id, "id");
        version.tenantId = tenantId;
        version.quoteId = quoteId;
        version.versionNumber = versionNumber;
        version.status = Status.ACTIVE;
        version.subtotal = totals.subtotal();
        version.discountTotal = totals.discountTotal();
        version.taxTotal = totals.taxTotal();
        version.total = totals.total();
        version.validUntil = validUntil;
        version.snapshotHash = snapshotHash;
        version.createdBy = createdBy;
        version.createdAt = now;
        return version;
    }

    public void markSuperseded() {
        if (status == Status.SUPERSEDED) {
            return;
        }
        this.status = Status.SUPERSEDED;
    }

    public UUID getId() {
        return id;
    }

    public UUID getQuoteId() {
        return quoteId;
    }

    public int getVersionNumber() {
        return versionNumber;
    }

    public Status getStatus() {
        return status;
    }

    public BigDecimal getSubtotal() {
        return subtotal;
    }

    public BigDecimal getDiscountTotal() {
        return discountTotal;
    }

    public BigDecimal getTaxTotal() {
        return taxTotal;
    }

    public BigDecimal getTotal() {
        return total;
    }

    public Instant getValidUntil() {
        return validUntil;
    }

    public String getSnapshotHash() {
        return snapshotHash;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
