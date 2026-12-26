package com.nexsys.marketplace.network.domain;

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
import java.time.Instant;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * Compromiso de un contrato por periodo (WF-08): minimo de cantidad y/o monto, con el consumo
 * acumulado. {@link #consume} solo suma: el consumo no decrece nunca; se marca {@code MET} al alcanzar
 * el minimo (el que este definido). Un consumo negativo o en un compromiso cerrado se rechaza.
 */
@Entity
@Table(name = "contract_commitment")
public class ContractCommitment {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "contract_id", nullable = false, updatable = false)
    private UUID contractId;

    @Column(name = "period_start", nullable = false)
    private LocalDate periodStart;

    @Column(name = "period_end", nullable = false)
    private LocalDate periodEnd;

    @Column(name = "minimum_quantity")
    private Integer minimumQuantity;

    @Column(name = "minimum_amount", precision = 19, scale = 4)
    private BigDecimal minimumAmount;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "consumed_quantity", nullable = false)
    private int consumedQuantity;

    @Column(name = "consumed_amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal consumedAmount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private CommitmentStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Version
    private long version;

    protected ContractCommitment() {
        // Requerido por JPA.
    }

    private ContractCommitment(UUID id, UUID tenantId, UUID contractId, LocalDate periodStart, LocalDate periodEnd,
                               Integer minimumQuantity, BigDecimal minimumAmount, String currency) {
        this.id = Objects.requireNonNull(id, "id");
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.contractId = Objects.requireNonNull(contractId, "contractId");
        Objects.requireNonNull(periodStart, "periodStart");
        Objects.requireNonNull(periodEnd, "periodEnd");
        if (!periodEnd.isAfter(periodStart)) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "periodEnd debe ser posterior a periodStart");
        }
        if (minimumQuantity == null && minimumAmount == null) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED,
                    "El compromiso requiere minimumQuantity o minimumAmount");
        }
        if (minimumQuantity != null && minimumQuantity <= 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "minimumQuantity debe ser mayor que 0");
        }
        if (minimumAmount != null && minimumAmount.signum() < 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "minimumAmount no puede ser negativo");
        }
        if (currency == null || !currency.trim().matches("^[A-Za-z]{3}$")) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La moneda debe ser un codigo ISO de tres letras");
        }
        this.periodStart = periodStart;
        this.periodEnd = periodEnd;
        this.minimumQuantity = minimumQuantity;
        this.minimumAmount = minimumAmount;
        this.currency = currency.trim().toUpperCase(Locale.ROOT);
        this.consumedQuantity = 0;
        this.consumedAmount = BigDecimal.ZERO;
        this.status = CommitmentStatus.OPEN;
        this.createdAt = Instant.now();
    }

    public static ContractCommitment open(UUID id, UUID tenantId, UUID contractId, LocalDate periodStart,
                                          LocalDate periodEnd, Integer minimumQuantity, BigDecimal minimumAmount,
                                          String currency) {
        return new ContractCommitment(id, tenantId, contractId, periodStart, periodEnd, minimumQuantity,
                minimumAmount, currency);
    }

    /**
     * Acumula consumo (solo suma) y marca {@code MET} si se alcanza el minimo definido.
     * Un consumo negativo es {@code 400 VALIDATION_FAILED}; en un compromiso {@code CLOSED} es {@code 409}.
     */
    public void consume(int quantity, BigDecimal amount) {
        if (quantity < 0 || amount == null || amount.signum() < 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED,
                    "El consumo debe tener cantidad y monto no negativos");
        }
        if (status == CommitmentStatus.CLOSED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, "El compromiso esta CLOSED");
        }
        this.consumedQuantity += quantity;
        this.consumedAmount = this.consumedAmount.add(amount);
        if (reachedMinimum()) {
            this.status = CommitmentStatus.MET;
        }
    }

    /** {@code true} si se alcanzo el minimo de cantidad o de monto (el que este definido). */
    public boolean reachedMinimum() {
        boolean quantityMet = minimumQuantity != null && consumedQuantity >= minimumQuantity;
        boolean amountMet = minimumAmount != null && consumedAmount.compareTo(minimumAmount) >= 0;
        return quantityMet || amountMet;
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public UUID getContractId() {
        return contractId;
    }

    public LocalDate getPeriodStart() {
        return periodStart;
    }

    public LocalDate getPeriodEnd() {
        return periodEnd;
    }

    public Integer getMinimumQuantity() {
        return minimumQuantity;
    }

    public BigDecimal getMinimumAmount() {
        return minimumAmount;
    }

    public String getCurrency() {
        return currency;
    }

    public int getConsumedQuantity() {
        return consumedQuantity;
    }

    public BigDecimal getConsumedAmount() {
        return consumedAmount;
    }

    public CommitmentStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
