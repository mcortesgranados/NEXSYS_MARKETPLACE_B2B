package com.nexsys.marketplace.pricing.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Regla de precio de una lista (WF-16): tipo, ambito (SKU, PRODUCT, CATEGORY o MANUFACTURER con
 * {@code scopeRef}; en MANUFACTURER {@code scopeRef} nulo significa cualquier fabricante), ajuste
 * {@code PERCENT} sobre la base o {@code FIXED} por unidad multiplicado por la cantidad, prioridad
 * 0..1000, {@code stackable}, condiciones JSON (solo {@code {"minQuantity": N}}: la regla aplica si la
 * cantidad es al menos N) y vigencia opcional {@code [validFrom, validTo]}.
 */
@Entity
@Table(name = "price_rule")
public class PriceRule {

    private static final Pattern MIN_QUANTITY = Pattern.compile("\"minQuantity\"\\s*:\\s*(\\d+)");

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "price_list_id", nullable = false, updatable = false)
    private UUID priceListId;

    @Enumerated(EnumType.STRING)
    @Column(name = "rule_type", nullable = false, length = 32)
    private PriceRuleType ruleType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private PriceRuleScope scope;

    @Column(name = "scope_ref")
    private UUID scopeRef;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "conditions_json")
    private String conditionsJson;

    @Enumerated(EnumType.STRING)
    @Column(name = "adjustment_type", nullable = false, length = 16)
    private AdjustmentType adjustmentType;

    @Column(name = "adjustment_value", nullable = false, precision = 19, scale = 4)
    private BigDecimal value;

    @Column(nullable = false)
    private int priority;

    @Column(nullable = false)
    private boolean stackable;

    @Column(name = "valid_from")
    private LocalDate validFrom;

    @Column(name = "valid_to")
    private LocalDate validTo;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected PriceRule() {
        // Requerido por JPA.
    }

    public static PriceRule create(UUID tenantId, UUID priceListId, PriceRuleType ruleType, PriceRuleScope scope,
                                   UUID scopeRef, String conditionsJson, AdjustmentType adjustmentType,
                                   BigDecimal value, int priority, boolean stackable, LocalDate validFrom,
                                   LocalDate validTo) {
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(priceListId, "priceListId");
        Objects.requireNonNull(ruleType, "ruleType");
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(adjustmentType, "adjustmentType");
        if (scope != PriceRuleScope.MANUFACTURER && scopeRef == null) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "scopeRef es obligatorio salvo en MANUFACTURER");
        }
        if (value == null || value.signum() < 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "value no puede ser negativo");
        }
        if (adjustmentType == AdjustmentType.PERCENT && value.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "Un ajuste PERCENT no puede superar 100");
        }
        if (priority < 0 || priority > 1000) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "priority debe estar entre 0 y 1000");
        }
        if (validFrom != null && validTo != null && validTo.isBefore(validFrom)) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "validTo no puede ser anterior a validFrom");
        }
        PriceRule rule = new PriceRule();
        rule.id = UUID.randomUUID();
        rule.tenantId = tenantId;
        rule.priceListId = priceListId;
        rule.ruleType = ruleType;
        rule.scope = scope;
        rule.scopeRef = scopeRef;
        rule.conditionsJson = conditionsJson;
        rule.adjustmentType = adjustmentType;
        rule.value = value.setScale(4, RoundingMode.HALF_UP);
        rule.priority = priority;
        rule.stackable = stackable;
        rule.validFrom = validFrom;
        rule.validTo = validTo;
        rule.createdAt = Instant.now();
        return rule;
    }

    /** Vigente en {@code onDate} (extremos inclusivos; sin fechas, siempre vigente). */
    public boolean isValidAt(LocalDate onDate) {
        if (validFrom != null && onDate.isBefore(validFrom)) {
            return false;
        }
        return validTo == null || !onDate.isAfter(validTo);
    }

    /** {@code true} si el ambito de la regla cubre el contexto del SKU y la condicion de cantidad se cumple. */
    public boolean appliesTo(PriceContext context) {
        boolean scopeMatches = switch (scope) {
            case MANUFACTURER -> scopeRef == null || scopeRef.equals(context.manufacturerId());
            case CATEGORY -> scopeRef.equals(context.categoryId());
            case PRODUCT -> scopeRef.equals(context.productId());
            case SKU -> scopeRef.equals(context.skuId());
        };
        if (!scopeMatches) {
            return false;
        }
        Integer minQuantity = minQuantity();
        return minQuantity == null || context.quantity() >= minQuantity;
    }

    Integer minQuantity() {
        if (conditionsJson == null) {
            return null;
        }
        Matcher matcher = MIN_QUANTITY.matcher(conditionsJson);
        return matcher.find() ? Integer.valueOf(matcher.group(1)) : null;
    }

    /** Descuento que produce la regla sobre {@code base} para {@code quantity} unidades (escala 4). */
    public BigDecimal discountFor(BigDecimal base, int quantity) {
        BigDecimal raw = switch (adjustmentType) {
            case PERCENT -> base.multiply(value).divide(BigDecimal.valueOf(100), 8, RoundingMode.HALF_UP);
            case FIXED -> value.multiply(BigDecimal.valueOf(quantity));
        };
        return raw.setScale(4, RoundingMode.HALF_UP);
    }

    /** Clave del ambito para el corte de la pila: mismo scope y mismo scopeRef. */
    public String scopeKey() {
        return scope.name() + ":" + (scopeRef == null ? "*" : scopeRef);
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public UUID getPriceListId() {
        return priceListId;
    }

    public PriceRuleType getRuleType() {
        return ruleType;
    }

    public PriceRuleScope getScope() {
        return scope;
    }

    public UUID getScopeRef() {
        return scopeRef;
    }

    public String getConditionsJson() {
        return conditionsJson;
    }

    public AdjustmentType getAdjustmentType() {
        return adjustmentType;
    }

    public BigDecimal getValue() {
        return value;
    }

    public int getPriority() {
        return priority;
    }

    public boolean isStackable() {
        return stackable;
    }

    public LocalDate getValidFrom() {
        return validFrom;
    }

    public LocalDate getValidTo() {
        return validTo;
    }
}
