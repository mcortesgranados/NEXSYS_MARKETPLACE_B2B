package com.nexsys.marketplace.network.app;

import com.fasterxml.jackson.databind.JsonNode;
import com.nexsys.marketplace.network.domain.ContractRuleScope;
import com.nexsys.marketplace.network.domain.ContractRuleType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

/** Alta de una regla de contrato (WF-08); {@code value} debe ser un objeto JSON. */
public record AddContractRuleRequest(
        @NotNull ContractRuleType ruleType,
        ContractRuleScope scope,
        UUID scopeRef,
        @NotNull JsonNode value,
        @Min(0) @Max(1000) Integer priority,
        boolean stackable) {
}

