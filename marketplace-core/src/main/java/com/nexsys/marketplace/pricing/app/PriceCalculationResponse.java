package com.nexsys.marketplace.pricing.app;

import com.fasterxml.jackson.databind.JsonNode;
import com.nexsys.marketplace.pricing.domain.PriceCalculation;

import java.util.UUID;

/**
 * Respuesta de un {@code PriceCalculation} (WF-15). Los importes van como cadena decimal (05 §4.1) y el
 * {@code breakdown} como lista JSON de los 7 pasos tal como se persistio.
 */
public record PriceCalculationResponse(
        UUID id,
        UUID partnerId,
        UUID skuId,
        int quantity,
        Integer termMonths,
        String currency,
        String basePrice,
        String discountTotal,
        String finalPrice,
        UUID priceListId,
        Long priceListVersion,
        String inputsHash,
        String calculatedAt,
        String asOf,
        String validUntil,
        JsonNode breakdown,
        boolean requiresApproval,
        String effectiveCapPercent,
        boolean discountCapApplied,
        UUID approvalId) {

    public static PriceCalculationResponse from(PriceCalculation calculation, JsonNode breakdown) {
        return from(calculation, breakdown, null);
    }

    public static PriceCalculationResponse from(PriceCalculation calculation, JsonNode breakdown, UUID approvalId) {
        return new PriceCalculationResponse(
                calculation.getId(),
                calculation.getPartnerId(),
                calculation.getSkuId(),
                calculation.getQuantity(),
                calculation.getTermMonths(),
                calculation.getCurrency(),
                calculation.getBasePrice().toPlainString(),
                calculation.getDiscountTotal().toPlainString(),
                calculation.getFinalPrice().toPlainString(),
                calculation.getPriceListId(),
                calculation.getPriceListVersion(),
                calculation.getInputsHash(),
                calculation.getCalculatedAt().toString(),
                calculation.getAsOf().toString(),
                calculation.getValidUntil() == null ? null : calculation.getValidUntil().toString(),
                breakdown,
                calculation.isRequiresApproval(),
                calculation.getEffectiveCapPercent() == null ? null : calculation.getEffectiveCapPercent().toPlainString(),
                calculation.isDiscountCapApplied(),
                approvalId);
    }
}
