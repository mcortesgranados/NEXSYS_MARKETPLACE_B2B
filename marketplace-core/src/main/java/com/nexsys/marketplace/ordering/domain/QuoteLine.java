package com.nexsys.marketplace.ordering.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.UUID;

/** Linea de una version de cotizacion (WF-23): precio congelado, descuento, impuesto y disponibilidad observada. */
@Entity
@Table(name = "quote_line")
public class QuoteLine {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "quote_version_id", nullable = false, updatable = false)
    private UUID quoteVersionId;

    @Column(name = "sku_id", nullable = false, updatable = false)
    private UUID skuId;

    @Column(nullable = false, updatable = false)
    private int quantity;

    @Column(name = "term_months", updatable = false)
    private Integer termMonths;

    @Column(name = "unit_price", nullable = false, precision = 19, scale = 4, updatable = false)
    private BigDecimal unitPrice;

    @Column(name = "discount_percent", nullable = false, precision = 9, scale = 4, updatable = false)
    private BigDecimal discountPercent;

    @Column(name = "discount_amount", nullable = false, precision = 19, scale = 4, updatable = false)
    private BigDecimal discountAmount;

    @Column(name = "tax_rate", nullable = false, precision = 9, scale = 4, updatable = false)
    private BigDecimal taxRate;

    @Column(name = "tax_amount", nullable = false, precision = 19, scale = 4, updatable = false)
    private BigDecimal taxAmount;

    @Column(nullable = false, precision = 19, scale = 4, updatable = false)
    private BigDecimal total;

    @Column(name = "price_calculation_id", nullable = false, updatable = false)
    private UUID priceCalculationId;

    @Column(name = "price_valid_until", nullable = false, updatable = false)
    private Instant priceValidUntil;

    @Column(name = "availability_atp", updatable = false)
    private Integer availabilityAtp;

    @Column(name = "availability_observed_at", updatable = false)
    private Instant availabilityObservedAt;

    protected QuoteLine() {
    }

    public static QuoteLine create(UUID tenantId, UUID quoteVersionId, UUID skuId, int quantity, Integer termMonths,
                                   BigDecimal unitPrice, BigDecimal total, UUID priceCalculationId,
                                   Instant priceValidUntil, Integer availabilityAtp, Instant availabilityObservedAt) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("La cantidad debe ser mayor que cero");
        }
        BigDecimal gross = unitPrice.multiply(BigDecimal.valueOf(quantity)).setScale(4, RoundingMode.HALF_UP);
        QuoteLine line = new QuoteLine();
        line.id = UUID.randomUUID();
        line.tenantId = tenantId;
        line.quoteVersionId = quoteVersionId;
        line.skuId = skuId;
        line.quantity = quantity;
        line.termMonths = termMonths;
        line.unitPrice = unitPrice.setScale(4, RoundingMode.HALF_UP);
        line.discountPercent = gross.signum() == 0 ? BigDecimal.ZERO.setScale(4)
                : gross.subtract(total).multiply(BigDecimal.valueOf(100)).divide(gross, 4, RoundingMode.HALF_UP);
        line.discountAmount = gross.subtract(total).setScale(4, RoundingMode.HALF_UP);
        line.taxRate = BigDecimal.ZERO.setScale(4);
        line.taxAmount = BigDecimal.ZERO.setScale(4);
        line.total = total.setScale(4, RoundingMode.HALF_UP);
        line.priceCalculationId = priceCalculationId;
        line.priceValidUntil = priceValidUntil;
        line.availabilityAtp = availabilityAtp;
        line.availabilityObservedAt = availabilityObservedAt;
        return line;
    }

    public UUID getId() {
        return id;
    }

    public UUID getQuoteVersionId() {
        return quoteVersionId;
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

    public BigDecimal getUnitPrice() {
        return unitPrice;
    }

    public BigDecimal getDiscountPercent() {
        return discountPercent;
    }

    public BigDecimal getDiscountAmount() {
        return discountAmount;
    }

    public BigDecimal getTaxRate() {
        return taxRate;
    }

    public BigDecimal getTaxAmount() {
        return taxAmount;
    }

    public BigDecimal getTotal() {
        return total;
    }

    public UUID getPriceCalculationId() {
        return priceCalculationId;
    }

    public Instant getPriceValidUntil() {
        return priceValidUntil;
    }

    public Integer getAvailabilityAtp() {
        return availabilityAtp;
    }

    public Instant getAvailabilityObservedAt() {
        return availabilityObservedAt;
    }
}
