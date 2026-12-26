package com.nexsys.marketplace.network.app;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexsys.marketplace.network.domain.ContractRule;

import java.util.UUID;

/** Vista HTTP de una regla de contrato (WF-08). */
public record ContractRuleResponse(UUID id, UUID contractId, String ruleType, String scope, UUID scopeRef,
                                   JsonNode value, int priority, boolean stackable, int specificity) {

    public static ContractRuleResponse from(ContractRule rule, ObjectMapper mapper) {
        return new ContractRuleResponse(rule.getId(), rule.getContractId(), rule.getRuleType().name(),
                rule.getScope().name(), rule.getScopeRef(), readTree(mapper, rule.getValueJson()),
                rule.getPriority(), rule.isStackable(), rule.specificity());
    }

    static JsonNode readTree(ObjectMapper mapper, String json) {
        try {
            return json == null ? null : mapper.readTree(json);
        } catch (Exception unreadable) {
            return null;
        }
    }
}

