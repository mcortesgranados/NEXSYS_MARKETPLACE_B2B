package com.nexsys.marketplace.pricing.app;

import com.fasterxml.jackson.databind.JsonNode;
import com.nexsys.marketplace.pricing.domain.AdjustmentType;
import com.nexsys.marketplace.pricing.domain.PriceRuleScope;
import com.nexsys.marketplace.pricing.domain.PriceRuleType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Regla de precio de una lista (WF-16): tipo, ambito, condicion ({"minQuantity": N}), ajuste, prioridad y vigencia. */
public record AddPriceRuleRequest(
        @NotNull PriceRuleType ruleType,
        @NotNull PriceRuleScope scope,
        UUID scopeRef,
        JsonNode conditions,
        @NotNull AdjustmentType adjustmentType,
        @NotNull @DecimalMin("0") BigDecimal value,
        @Min(0) @Max(1000) int priority,
        boolean stackable,
        LocalDate validFrom,
        LocalDate validTo) {
}
