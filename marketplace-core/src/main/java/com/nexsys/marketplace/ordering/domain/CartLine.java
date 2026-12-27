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
import java.util.UUID;

/** Linea de carrito (WF-22): referencia el PriceCalculation que la respalda y su vigencia. */
@Entity
@Table(name = "cart_line")
public class CartLine {

    public enum Status {
        OK,
        PRICE_EXPIRED
    }

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "cart_id", nullable = false, updatable = false)
    private UUID cartId;

    @Column(name = "sku_id", nullable = false)
    private UUID skuId;

    @Column(nullable = false)
    private int quantity;

    @Column(name = "term_months")
    private Integer termMonths;

    @Column(name = "price_calculation_id", nullable = false)
    private UUID priceCalculationId;

    @Column(name = "unit_price", nullable = false, precision = 19, scale = 4)
    private BigDecimal unitPrice;

    @Column(name = "final_price", nullable = false, precision = 19, scale = 4)
    private BigDecimal finalPrice;

    @Column(name = "price_valid_until", nullable = false)
    private Instant priceValidUntil;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Status status;

    @Column(nullable = false)
    private boolean repriced;

    @Column(name = "availability_atp")
    private Integer availabilityAtp;

    @Column(name = "availability_observed_at")
    private Instant availabilityObservedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected CartLine() {
    }

    public static CartLine create(UUID tenantId, UUID cartId, UUID skuId, int quantity, Integer termMonths,
                                  UUID priceCalculationId, BigDecimal unitPrice, BigDecimal finalPrice,
                                  Instant priceValidUntil, Instant now) {
        if (quantity <= 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La cantidad debe ser mayor que cero");
        }
        if (termMonths != null && termMonths <= 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "termMonths debe ser mayor que cero");
        }
        CartLine line = new CartLine();
        line.id = UUID.randomUUID();
        line.tenantId = tenantId;
        line.cartId = cartId;
        line.skuId = skuId;
        line.status = Status.OK;
        line.createdAt = now;
        line.applyPrice(quantity, termMonths, priceCalculationId, unitPrice, finalPrice, priceValidUntil);
        return line;
    }

    /** Nuevo calculo o nueva cantidad sobre la misma linea; deja status OK y no marca repriced. */
    public void applyPrice(int quantity, Integer termMonths, UUID newCalculationId, BigDecimal newUnitPrice,
                           BigDecimal newFinalPrice, Instant newValidUntil) {
        this.quantity = quantity;
        this.termMonths = termMonths;
        this.priceCalculationId = newCalculationId;
        this.unitPrice = newUnitPrice;
        this.finalPrice = newFinalPrice;
        this.priceValidUntil = newValidUntil;
        this.status = Status.OK;
    }

    /** Recalculo con precio vencido: nuevo calculo, estado OK y marca de repriced. */
    public void reprice(UUID newCalculationId, BigDecimal newUnitPrice, BigDecimal newFinalPrice, Instant newValidUntil) {
        applyPrice(this.quantity, this.termMonths, newCalculationId, newUnitPrice, newFinalPrice, newValidUntil);
        this.repriced = true;
    }

    public void markPriceExpired() {
        this.status = Status.PRICE_EXPIRED;
    }

    public void recordAvailability(Integer atp, Instant observedAt) {
        this.availabilityAtp = atp;
        this.availabilityObservedAt = observedAt;
    }

    public boolean isPriceValidAt(Instant now) {
        return priceValidUntil.isAfter(now);
    }

    public UUID getId() {
        return id;
    }

    public UUID getCartId() {
        return cartId;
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

    public UUID getPriceCalculationId() {
        return priceCalculationId;
    }

    public BigDecimal getUnitPrice() {
        return unitPrice;
    }

    public BigDecimal getFinalPrice() {
        return finalPrice;
    }

    public Instant getPriceValidUntil() {
        return priceValidUntil;
    }

    public Status getStatus() {
        return status;
    }

    public boolean isRepriced() {
        return repriced;
    }

    public Integer getAvailabilityAtp() {
        return availabilityAtp;
    }

    public Instant getAvailabilityObservedAt() {
        return availabilityObservedAt;
    }
}
