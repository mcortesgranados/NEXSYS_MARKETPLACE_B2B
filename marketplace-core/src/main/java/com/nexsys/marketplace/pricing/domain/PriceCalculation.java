package com.nexsys.marketplace.pricing.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/**
 * Precio calculado e inmutable (WF-15, 02 §4.3, 05 §4.2 paso 7): guarda la lista y su version, el
 * desglose de 7 pasos ({@code breakdown_json}), {@code inputsHash}, {@code calculatedAt}, {@code asOf} y
 * {@code validUntil}. No tiene setters ni se actualiza: la base lo protege con el trigger
 * {@code price_calculation_no_update_delete} de {@code V9}. Es anterior a impuestos.
 */
@Entity
@Table(name = "price_calculation")
public class PriceCalculation {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "partner_id", nullable = false, updatable = false)
    private UUID partnerId;

    @Column(name = "sku_id", nullable = false, updatable = false)
    private UUID skuId;

    @Column(nullable = false, updatable = false)
    private int quantity;

    @Column(name = "term_months", updatable = false)
    private Integer termMonths;

    @Column(nullable = false, updatable = false, length = 3)
    private String currency;

    @Column(name = "base_price", nullable = false, updatable = false, precision = 19, scale = 4)
    private BigDecimal basePrice;

    @Column(name = "discount_total", nullable = false, updatable = false, precision = 19, scale = 4)
    private BigDecimal discountTotal;

    @Column(name = "final_price", nullable = false, updatable = false, precision = 19, scale = 4)
    private BigDecimal finalPrice;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "breakdown_json", nullable = false, updatable = false)
    private String breakdownJson;

    @Column(name = "price_list_id", updatable = false)
    private UUID priceListId;

    @Column(name = "price_list_version", updatable = false)
    private Long priceListVersion;

    @Column(name = "inputs_hash", nullable = false, updatable = false, length = 64)
    private String inputsHash;

    @Column(name = "calculated_at", nullable = false, updatable = false)
    private Instant calculatedAt;

    @Column(name = "as_of", nullable = false, updatable = false)
    private LocalDate asOf;

    @Column(name = "valid_until", updatable = false)
    private Instant validUntil;

    @Column(name = "requires_approval", nullable = false, updatable = false)
    private boolean requiresApproval;

    @Column(name = "effective_cap_percent", updatable = false, precision = 9, scale = 4)
    private BigDecimal effectiveCapPercent;

    @Column(name = "discount_cap_applied", nullable = false, updatable = false)
    private boolean discountCapApplied;

    protected PriceCalculation() {
        // Requerido por JPA.
    }

    /**
     * Registra un calculo: el precio y el desglose los produce {@link PricingEngine}; aqui solo se congela
     * el resultado con su identidad y su fecha de calculo.
     */
    public static PriceCalculation record(UUID tenantId, UUID partnerId, UUID skuId, int quantity,
                                          Integer termMonths, PricingResult result, String breakdownJson,
                                          Instant calculatedAt, LocalDate asOf) {
        Objects.requireNonNull(result, "result");
        if (breakdownJson == null || breakdownJson.isBlank()) {
            throw new IllegalArgumentException("breakdownJson es obligatorio");
        }
        return new PriceCalculation(UUID.randomUUID(), tenantId, partnerId, skuId, quantity, termMonths, asOf,
                result, breakdownJson, calculatedAt);
    }

    private PriceCalculation(UUID id, UUID tenantId, UUID partnerId, UUID skuId, int quantity, Integer termMonths,
                             LocalDate asOf, PricingResult result, String breakdownJson, Instant calculatedAt) {
        this.id = id;
        this.tenantId = tenantId;
        this.partnerId = partnerId;
        this.skuId = skuId;
        this.quantity = quantity;
        this.termMonths = termMonths;
        this.currency = result.currency();
        this.basePrice = result.basePrice();
        this.discountTotal = result.discountTotal();
        this.finalPrice = result.finalPrice();
        this.breakdownJson = breakdownJson;
        this.priceListId = result.priceListId();
        this.priceListVersion = result.priceListVersion();
        this.inputsHash = result.inputsHash();
        this.calculatedAt = Objects.requireNonNull(calculatedAt, "calculatedAt");
        this.asOf = Objects.requireNonNull(asOf, "asOf");
        this.validUntil = result.validUntil();
        this.requiresApproval = result.requiresApproval();
        this.effectiveCapPercent = result.effectiveCapPercent();
        this.discountCapApplied = result.discountCapApplied();
    }

    public boolean isRequiresApproval() {
        return requiresApproval;
    }

    public BigDecimal getEffectiveCapPercent() {
        return effectiveCapPercent;
    }

    public boolean isDiscountCapApplied() {
        return discountCapApplied;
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

    public UUID getSkuId() {
        return skuId;
    }

    public int getQuantity() {
        return quantity;
    }

    public Integer getTermMonths() {
        return termMonths;
    }

    public String getCurrency() {
        return currency;
    }

    public BigDecimal getBasePrice() {
        return basePrice;
    }

    public BigDecimal getDiscountTotal() {
        return discountTotal;
    }

    public BigDecimal getFinalPrice() {
        return finalPrice;
    }

    public String getBreakdownJson() {
        return breakdownJson;
    }

    public UUID getPriceListId() {
        return priceListId;
    }

    public Long getPriceListVersion() {
        return priceListVersion;
    }

    public String getInputsHash() {
        return inputsHash;
    }

    public Instant getCalculatedAt() {
        return calculatedAt;
    }

    public LocalDate getAsOf() {
        return asOf;
    }

    public Instant getValidUntil() {
        return validUntil;
    }
}
