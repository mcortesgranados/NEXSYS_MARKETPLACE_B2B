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
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

@Entity
@Table(name = "partner")
public class Partner {

    private static final Pattern CODE_PATTERN = Pattern.compile("^[A-Z0-9][A-Z0-9_-]{2,31}$");

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID tenantId;

    @Column(nullable = false, length = 32)
    private String code;

    @Column(nullable = false, length = 200)
    private String legalName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private PartnerType type;

    @Column(nullable = false, length = 32)
    private String tier;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private PartnerStatus status;

    @Column(name = "parent_id")
    private UUID parentId;

    @Column(length = 16)
    private String territory;

    @Column(length = 32)
    private String segment;

    @Column(name = "payment_terms", nullable = false)
    private int paymentTerms;

    @Enumerated(EnumType.STRING)
    @Column(name = "risk_status", nullable = false, length = 16)
    private PartnerRiskStatus riskStatus;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal creditLimit;

    @Column(nullable = false, length = 3)
    private String creditCurrency;

    @Column(nullable = false)
    private Instant createdAt;

    @Version
    private long version;

    protected Partner() {
        // Requerido por JPA.
    }

    private Partner(
            UUID id,
            UUID tenantId,
            String code,
            String legalName,
            PartnerType type,
            String tier,
            BigDecimal creditLimit,
            String creditCurrency
    ) {
        this.id = Objects.requireNonNull(id, "id");
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.code = normalizeCode(code);
        this.legalName = requireLegalName(legalName);
        this.type = Objects.requireNonNull(type, "type");
        this.tier = requireTier(tier);
        this.status = PartnerStatus.ACTIVE;
        this.riskStatus = PartnerRiskStatus.NORMAL;
        this.creditLimit = requireCreditLimit(creditLimit);
        this.creditCurrency = normalizeCurrency(creditCurrency);
        this.createdAt = Instant.now();
    }

    /** Alta con perfil comercial: jerarquia, territorio, segmento y plazo de pago (WF-07). */
    public static Partner create(UUID tenantId, String code, String legalName, PartnerType type, String tier,
                                 BigDecimal creditLimit, String creditCurrency, UUID parentId, String territory,
                                 String segment, int paymentTerms) {
        Partner partner = create(tenantId, code, legalName, type, tier, creditLimit, creditCurrency);
        if (parentId != null && parentId.equals(partner.id)) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "Un partner no puede ser su propio padre");
        }
        if (paymentTerms < 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "paymentTerms no puede ser negativo");
        }
        partner.parentId = parentId;
        partner.territory = optionalUpper(territory, 16, "territory");
        partner.segment = optionalUpper(segment, 32, "segment");
        partner.paymentTerms = paymentTerms;
        return partner;
    }

    /** Cambia el limite de credito y su moneda; un limite negativo es {@code 422 INVALID_CREDIT_LIMIT}. */
    public void changeCreditLimit(BigDecimal newLimit, String newCurrency) {
        this.creditLimit = requireCreditLimit(newLimit);
        this.creditCurrency = normalizeCurrency(newCurrency);
    }

    /** Perfil de credito (limite, moneda, plazo, riesgo) que consulta la confirmacion de la orden. */
    public CreditProfile creditProfile() {
        return new CreditProfile(creditLimit, creditCurrency, paymentTerms, riskStatus);
    }

    /** {@code true} si el partner puede confirmar una orden por {@code amount} en {@code currency}. */
    public boolean canOrder(BigDecimal amount, String currency) {
        return status != PartnerStatus.BLOCKED && creditProfile().canOrder(amount, currency);
    }

    private static String optionalUpper(String raw, int max, String field) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim().toUpperCase(Locale.ROOT);
        if (value.length() > max) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, field + " supera " + max + " caracteres");
        }
        return value;
    }

    public static Partner create(
            UUID tenantId,
            String code,
            String legalName,
            PartnerType type,
            String tier,
            BigDecimal creditLimit,
            String creditCurrency
    ) {
        return new Partner(
                UUID.randomUUID(),
                tenantId,
                code,
                legalName,
                type,
                tier,
                creditLimit,
                creditCurrency
        );
    }

    public void block() {
        if (status == PartnerStatus.BLOCKED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, "El partner ya esta bloqueado");
        }
        this.status = PartnerStatus.BLOCKED;
        this.riskStatus = PartnerRiskStatus.BLOCKED;
    }

    public void activate() {
        if (status == PartnerStatus.ACTIVE) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, "El partner ya esta activo");
        }
        this.status = PartnerStatus.ACTIVE;
        this.riskStatus = PartnerRiskStatus.NORMAL;
    }

    private static String normalizeCode(String raw) {
        if (raw == null) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El codigo del partner es obligatorio");
        }
        String value = raw.trim().toUpperCase(Locale.ROOT);
        if (!CODE_PATTERN.matcher(value).matches()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED,
                    "El codigo debe tener 3 a 32 caracteres: letras, numeros, guion o guion bajo"
            );
        }
        return value;
    }

    private static String requireLegalName(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La razon social es obligatoria");
        }
        String value = raw.trim();
        if (value.length() > 200) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La razon social excede 200 caracteres");
        }
        return value;
    }

    private static String requireTier(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El nivel comercial es obligatorio");
        }
        return raw.trim().toUpperCase(Locale.ROOT);
    }

    private static BigDecimal requireCreditLimit(BigDecimal raw) {
        if (raw == null || raw.signum() < 0) {
            throw new DomainException(ErrorCode.INVALID_CREDIT_LIMIT, "El cupo de credito no puede ser negativo");
        }
        return raw.setScale(4, java.math.RoundingMode.HALF_UP);
    }

    private static String normalizeCurrency(String raw) {
        if (raw == null) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La moneda de credito es obligatoria");
        }
        String value = raw.trim().toUpperCase(Locale.ROOT);
        if (!value.matches("^[A-Z]{3}$")) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La moneda debe tener 3 letras ISO 4217");
        }
        return value;
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public String getCode() {
        return code;
    }

    public String getLegalName() {
        return legalName;
    }

    public PartnerType getType() {
        return type;
    }

    public String getTier() {
        return tier;
    }

    public PartnerStatus getStatus() {
        return status;
    }

    public BigDecimal getCreditLimit() {
        return creditLimit;
    }

    public String getCreditCurrency() {
        return creditCurrency;
    }

    public UUID getParentId() {
        return parentId;
    }

    public String getTerritory() {
        return territory;
    }

    public String getSegment() {
        return segment;
    }

    public int getPaymentTerms() {
        return paymentTerms;
    }

    public PartnerRiskStatus getRiskStatus() {
        return riskStatus;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public long getVersion() {
        return version;
    }
}
