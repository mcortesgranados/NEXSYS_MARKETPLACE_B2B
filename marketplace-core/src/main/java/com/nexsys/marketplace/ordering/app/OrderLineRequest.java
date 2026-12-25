package com.nexsys.marketplace.ordering.app;

import com.nexsys.marketplace.ordering.domain.OrderLineDraft;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.util.UUID;

/** Linea explicita de una orden en creacion. Los importes se validan tambien en el dominio. */
public record OrderLineRequest(
        @NotNull UUID skuId,
        @Min(1) int quantity,
        @NotNull @DecimalMin("0") BigDecimal unitPrice,
        @DecimalMin("0") BigDecimal discountAmount,
        @DecimalMin("0") BigDecimal taxAmount,
        @Min(1) Integer termMonths
) {

    public OrderLineDraft toDraft() {
        return new OrderLineDraft(skuId, quantity, unitPrice, discountAmount, taxAmount, termMonths);
    }
}
