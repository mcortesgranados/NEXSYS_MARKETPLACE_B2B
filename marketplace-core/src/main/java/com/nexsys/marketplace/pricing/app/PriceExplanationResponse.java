package com.nexsys.marketplace.pricing.app;

import com.fasterxml.jackson.databind.JsonNode;
import com.nexsys.marketplace.pricing.domain.PriceCalculation;

import java.util.UUID;

/**
 * Explicacion de un precio ya emitido (WF-15, {@code GET /pricing/calculations/{id}/explain}): devuelve
 * el mismo desglose persistido, la version de la lista, el hash de entradas y la vigencia. No recalcula
 * nada: la IA y el portal solo explican un {@code PriceCalculation} existente (03 §7, 05 §4.2).
 */
public record PriceExplanationResponse(
        UUID calculationId,
        String currency,
        String finalPrice,
        UUID priceListId,
        Long priceListVersion,
        String inputsHash,
        String calculatedAt,
        String validUntil,
        JsonNode breakdown,
        String note) {

    public static PriceExplanationResponse from(PriceCalculation calculation, JsonNode breakdown) {
        return new PriceExplanationResponse(
                calculation.getId(),
                calculation.getCurrency(),
                calculation.getFinalPrice().toPlainString(),
                calculation.getPriceListId(),
                calculation.getPriceListVersion(),
                calculation.getInputsHash(),
                calculation.getCalculatedAt().toString(),
                calculation.getValidUntil() == null ? null : calculation.getValidUntil().toString(),
                breakdown,
                "Precio calculado en Pricing y persistido sin cambios; la explicacion no recalcula ni aplica descuentos.");
    }
}
