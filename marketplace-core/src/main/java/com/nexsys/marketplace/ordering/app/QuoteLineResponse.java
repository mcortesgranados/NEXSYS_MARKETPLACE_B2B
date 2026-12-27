package com.nexsys.marketplace.ordering.app;

import com.nexsys.marketplace.ordering.domain.QuoteLine;

import java.util.UUID;

public record QuoteLineResponse(UUID id, UUID skuId, int quantity, Integer termMonths, String unitPrice,
                                String discountPercent, String discountAmount, String taxRate, String taxAmount,
                                String total, UUID priceCalculationId, String priceValidUntil, Integer availabilityAtp,
                                String availabilityObservedAt) {

    public static QuoteLineResponse from(QuoteLine line) {
        return new QuoteLineResponse(line.getId(), line.getSkuId(), line.getQuantity(), line.getTermMonths(),
                line.getUnitPrice().toPlainString(), line.getDiscountPercent().toPlainString(),
                line.getDiscountAmount().toPlainString(), line.getTaxRate().toPlainString(),
                line.getTaxAmount().toPlainString(), line.getTotal().toPlainString(), line.getPriceCalculationId(),
                line.getPriceValidUntil().toString(), line.getAvailabilityAtp(),
                line.getAvailabilityObservedAt() == null ? null : line.getAvailabilityObservedAt().toString());
    }
}
