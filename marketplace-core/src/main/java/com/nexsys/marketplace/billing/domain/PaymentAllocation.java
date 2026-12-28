package com.nexsys.marketplace.billing.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "payment_allocation")
public class PaymentAllocation {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "invoice_id", nullable = false, updatable = false)
    private Invoice invoice;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "payment_reference", nullable = false, length = 120, updatable = false)
    private String paymentReference;

    @Column(nullable = false, precision = 19, scale = 4, updatable = false)
    private BigDecimal amount;

    @Column(name = "allocated_at", nullable = false, updatable = false)
    private Instant allocatedAt;

    protected PaymentAllocation() {
        // Requerido por JPA.
    }

    private PaymentAllocation(Invoice invoice, String paymentReference, BigDecimal amount, Instant allocatedAt) {
        this.id = UUID.randomUUID();
        this.invoice = Objects.requireNonNull(invoice, "invoice");
        this.tenantId = invoice.getTenantId();
        this.paymentReference = requireReference(paymentReference);
        this.amount = requirePositive(amount);
        this.allocatedAt = Objects.requireNonNull(allocatedAt, "allocatedAt");
    }

    static PaymentAllocation create(Invoice invoice, String paymentReference, BigDecimal amount, Instant allocatedAt) {
        return new PaymentAllocation(invoice, paymentReference, amount, allocatedAt);
    }

    private static String requireReference(String value) {
        if (value == null || value.isBlank()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La referencia de pago es obligatoria");
        }
        String trimmed = value.trim();
        return trimmed.length() <= 120 ? trimmed : trimmed.substring(0, 120);
    }

    private static BigDecimal requirePositive(BigDecimal value) {
        if (value == null || value.signum() <= 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El monto del pago debe ser mayor que cero");
        }
        return value.setScale(4, RoundingMode.HALF_UP);
    }

    public UUID getId() {
        return id;
    }

    public String getPaymentReference() {
        return paymentReference;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public Instant getAllocatedAt() {
        return allocatedAt;
    }
}
