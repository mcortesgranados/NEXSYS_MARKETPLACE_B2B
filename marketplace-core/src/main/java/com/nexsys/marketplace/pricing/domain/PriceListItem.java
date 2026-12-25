package com.nexsys.marketplace.pricing.domain;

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
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "price_list_item")
public class PriceListItem {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "price_list_id", nullable = false)
    private PriceList priceList;

    /** Desnormalizado desde la lista en V3 (WF-04): sin esta columna RLS no puede aplicarse al item. */
    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(nullable = false, updatable = false)
    private UUID skuId;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal listPrice;

    @Column(nullable = false)
    private int minimumQuantity;

    @Column
    private Integer termMonths;

    protected PriceListItem() {
        // Requerido por JPA.
    }

    private PriceListItem(
            UUID id,
            UUID skuId,
            BigDecimal listPrice,
            int minimumQuantity,
            Integer termMonths
    ) {
        this.id = Objects.requireNonNull(id, "id");
        this.skuId = Objects.requireNonNull(skuId, "skuId");
        this.listPrice = validatePrice(listPrice);
        this.minimumQuantity = validateMinimumQuantity(minimumQuantity);
        this.termMonths = validateTermMonths(termMonths);
    }

    public static PriceListItem create(
            UUID skuId,
            BigDecimal listPrice,
            int minimumQuantity,
            Integer termMonths
    ) {
        return new PriceListItem(
                UUID.randomUUID(),
                skuId,
                listPrice,
                minimumQuantity,
                termMonths
        );
    }

    void attachTo(PriceList priceList) {
        if (this.priceList != null && !this.priceList.getId().equals(priceList.getId())) {
            throw new DomainException(ErrorCode.CONFLICT, "El item ya pertenece a otra lista");
        }
        this.priceList = priceList;
        this.tenantId = priceList.getTenantId();
    }

    private static BigDecimal validatePrice(BigDecimal raw) {
        if (raw == null || raw.signum() < 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El precio de lista no puede ser negativo");
        }
        return raw.setScale(4, RoundingMode.HALF_UP);
    }

    private static int validateMinimumQuantity(int value) {
        if (value <= 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La cantidad minima debe ser mayor que cero");
        }
        return value;
    }

    private static Integer validateTermMonths(Integer value) {
        if (value != null && value <= 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El termino en meses debe ser positivo");
        }
        return value;
    }

    public UUID getId() {
        return id;
    }

    public PriceList getPriceList() {
        return priceList;
    }

    public UUID getSkuId() {
        return skuId;
    }

    public BigDecimal getListPrice() {
        return listPrice;
    }

    public int getMinimumQuantity() {
        return minimumQuantity;
    }

    public Integer getTermMonths() {
        return termMonths;
    }
}
