package com.nexsys.marketplace.billing.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "credit_note")
public class CreditNote {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "invoice_id", nullable = false, updatable = false)
    private Invoice invoice;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(nullable = false, length = 500, updatable = false)
    private String reason;

    @Column(nullable = false, precision = 19, scale = 4, updatable = false)
    private BigDecimal amount;

    @Column(nullable = false, length = 3, updatable = false)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private CreditNoteStatus status;

    @Column(name = "issued_at", nullable = false, updatable = false)
    private Instant issuedAt;

    protected CreditNote() {
        // Requerido por JPA.
    }

    private CreditNote(Invoice invoice, String reason, BigDecimal amount, String currency, Instant issuedAt) {
        this.id = UUID.randomUUID();
        this.invoice = Objects.requireNonNull(invoice, "invoice");
        this.tenantId = invoice.getTenantId();
        this.reason = requireReason(reason);
        this.amount = requirePositive(amount);
        this.currency = normalizeCurrency(currency);
        this.status = CreditNoteStatus.ISSUED;
        this.issuedAt = Objects.requireNonNull(issuedAt, "issuedAt");
    }

    static CreditNote create(Invoice invoice, String reason, BigDecimal amount, String currency, Instant issuedAt) {
        return new CreditNote(invoice, reason, amount, currency, issuedAt);
    }

    private static String requireReason(String value) {
        if (value == null || value.isBlank()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El motivo de la nota credito es obligatorio");
        }
        String trimmed = value.trim();
        return trimmed.length() <= 500 ? trimmed : trimmed.substring(0, 500);
    }

    private static BigDecimal requirePositive(BigDecimal value) {
        if (value == null || value.signum() <= 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El monto de la nota credito debe ser mayor que cero");
        }
        return value.setScale(4, RoundingMode.HALF_UP);
    }

    private static String normalizeCurrency(String raw) {
        String value = raw.trim().toUpperCase(Locale.ROOT);
        if (!value.matches("^[A-Z]{3}$")) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La moneda de la nota credito debe ser ISO 4217");
        }
        return value;
    }

    public UUID getId() {
        return id;
    }

    public String getReason() {
        return reason;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getCurrency() {
        return currency;
    }

    public CreditNoteStatus getStatus() {
        return status;
    }

    public Instant getIssuedAt() {
        return issuedAt;
    }
}
