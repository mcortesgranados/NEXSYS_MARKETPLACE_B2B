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
 * Contrato comercial entre un partner y un fabricante (WF-08, 02 §4.2): condiciones, reglas,
 * compromisos, moneda y vigencia. Transiciones validas: {@code DRAFT → ACTIVE → SUSPENDED → ACTIVE} y
 * {@code ACTIVE → EXPIRED} (vencimiento por fecha) o {@code TERMINATED} (baja). Un contrato
 * {@code EXPIRED} o {@code TERMINATED} no vuelve a {@code ACTIVE} ({@code 409 ILLEGAL_STATE_TRANSITION}),
 * y un contrato vencido no es efectivo en fechas posteriores a {@code validTo}.
 */
@Entity
@Table(name = "contract")
public class Contract {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "partner_id", nullable = false, updatable = false)
    private UUID partnerId;

    @Column(name = "manufacturer_id", nullable = false, updatable = false)
    private UUID manufacturerId;

    @Column(nullable = false, length = 32)
    private String code;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private ContractType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private ContractStatus status;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "valid_from", nullable = false)
    private LocalDate validFrom;

    @Column(name = "valid_to", nullable = false)
    private LocalDate validTo;

    @Column(name = "payment_terms", nullable = false)
    private int paymentTerms;

    @Column(name = "credit_limit", nullable = false, precision = 19, scale = 4)
    private BigDecimal creditLimit;

    @Column(name = "auto_renew", nullable = false)
    private boolean autoRenew;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Version
    private long version;

    protected Contract() {
        // Requerido por JPA.
    }

    private Contract(UUID id, UUID tenantId, UUID partnerId, UUID manufacturerId, String code, ContractType type,
                     String currency, LocalDate validFrom, LocalDate validTo, int paymentTerms, BigDecimal creditLimit,
                     boolean autoRenew) {
        this.id = Objects.requireNonNull(id, "id");
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.partnerId = Objects.requireNonNull(partnerId, "partnerId");
        this.manufacturerId = Objects.requireNonNull(manufacturerId, "manufacturerId");
        if (code == null || code.isBlank() || code.trim().length() > 32) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El codigo del contrato es obligatorio (hasta 32)");
        }
        this.code = code.trim().toUpperCase(Locale.ROOT);
        this.type = Objects.requireNonNull(type, "type");
        if (currency == null || !currency.trim().matches("^[A-Za-z]{3}$")) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La moneda del contrato debe ser un ISO de tres letras");
        }
        this.currency = currency.trim().toUpperCase(Locale.ROOT);
        Objects.requireNonNull(validFrom, "validFrom");
        Objects.requireNonNull(validTo, "validTo");
        if (!validTo.isAfter(validFrom)) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "validTo debe ser posterior a validFrom");
        }
        this.validFrom = validFrom;
        this.validTo = validTo;
        if (paymentTerms < 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "paymentTerms no puede ser negativo");
        }
        if (creditLimit == null || creditLimit.signum() < 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "creditLimit no puede ser negativo");
        }
        this.paymentTerms = paymentTerms;
        this.creditLimit = creditLimit;
        this.autoRenew = autoRenew;
        this.status = ContractStatus.DRAFT;
        this.createdAt = Instant.now();
    }

    /** Alta del contrato en {@code DRAFT} (evento {@code ContractSigned}). */
    public static Contract sign(UUID id, UUID tenantId, UUID partnerId, UUID manufacturerId, String code,
                                ContractType type, String currency, LocalDate validFrom, LocalDate validTo,
                                int paymentTerms, BigDecimal creditLimit, boolean autoRenew) {
        return new Contract(id, tenantId, partnerId, manufacturerId, code, type, currency, validFrom, validTo,
                paymentTerms, creditLimit, autoRenew);
    }

    /** {@code DRAFT} o {@code SUSPENDED} → {@code ACTIVE}; desde {@code EXPIRED}/{@code TERMINATED}/{@code ACTIVE} es {@code 409}. */
    public void activate() {
        if (status == ContractStatus.EXPIRED || status == ContractStatus.TERMINATED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Un contrato " + status + " no puede volver a ACTIVE");
        }
        if (status == ContractStatus.ACTIVE) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, "El contrato ya esta ACTIVO");
        }
        this.status = ContractStatus.ACTIVE;
    }

    /** Solo un contrato {@code ACTIVE} se suspende. */
    public void suspend() {
        if (status != ContractStatus.ACTIVE) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Solo un contrato ACTIVO se puede suspender (estado " + status + ")");
        }
        this.status = ContractStatus.SUSPENDED;
    }

    /** Termina el contrato; un contrato ya terminado no se termina dos veces. */
    public void terminate() {
        if (status == ContractStatus.TERMINATED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, "El contrato ya esta TERMINATED");
        }
        this.status = ContractStatus.TERMINATED;
    }

    /** Marca {@code EXPIRED} si esta {@code ACTIVE} y la fecha ya paso {@code validTo}; {@code true} si vencio. */
    public boolean expireIfDue(LocalDate today) {
        if (status == ContractStatus.ACTIVE && today.isAfter(validTo)) {
            this.status = ContractStatus.EXPIRED;
            return true;
        }
        return false;
    }

    /** {@code true} si el contrato esta {@code ACTIVE} y la fecha cae dentro de su vigencia. */
    public boolean isEffectiveAt(LocalDate onDate) {
        return status == ContractStatus.ACTIVE && !onDate.isBefore(validFrom) && !onDate.isAfter(validTo);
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

    public UUID getManufacturerId() {
        return manufacturerId;
    }

    public String getCode() {
        return code;
    }

    public ContractType getType() {
        return type;
    }

    public ContractStatus getStatus() {
        return status;
    }

    public String getCurrency() {
        return currency;
    }

    public LocalDate getValidFrom() {
        return validFrom;
    }

    public LocalDate getValidTo() {
        return validTo;
    }

    public int getPaymentTerms() {
        return paymentTerms;
    }

    public BigDecimal getCreditLimit() {
        return creditLimit;
    }

    public boolean isAutoRenew() {
        return autoRenew;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
