package com.nexsys.marketplace.ordering.app;

import com.nexsys.marketplace.ordering.domain.CartLine;

import java.util.UUID;

public record CartLineResponse(UUID id, UUID skuId, int quantity, Integer termMonths, UUID priceCalculationId,
                               String unitPrice, String finalPrice, String priceValidUntil, String status,
                               boolean repriced, Integer availabilityAtp) {

    public static CartLineResponse from(CartLine line) {
        return new CartLineResponse(line.getId(), line.getSkuId(), line.getQuantity(), line.getTermMonths(),
                line.getPriceCalculationId(), line.getUnitPrice().toPlainString(), line.getFinalPrice().toPlainString(),
                line.getPriceValidUntil().toString(), line.getStatus().name(), line.isRepriced(),
                line.getAvailabilityAtp());
    }
}
