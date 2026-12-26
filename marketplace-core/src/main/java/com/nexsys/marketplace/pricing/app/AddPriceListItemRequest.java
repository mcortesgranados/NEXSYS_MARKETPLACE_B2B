package com.nexsys.marketplace.pricing.app;

import com.nexsys.marketplace.pricing.domain.PriceBasis;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.util.UUID;

/** Item de lista (WF-16): SKU, precio de lista, cantidad minima, termino opcional, base y prioridad. */
public record AddPriceListItemRequest(
        @NotNull UUID skuId,
        @NotNull @DecimalMin("0") BigDecimal listPrice,
        @Min(1) int minimumQuantity,
        @Min(1) Integer termMonths,
        PriceBasis priceBasis,
        @Min(0) int priority) {
}
