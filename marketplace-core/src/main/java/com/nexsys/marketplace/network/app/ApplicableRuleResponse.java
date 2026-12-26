package com.nexsys.marketplace.network.app;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexsys.marketplace.network.domain.ContractRule;

import java.util.UUID;

/** Regla aplicable devuelta por ContractEvaluator (WF-08), en orden de prioridad y especificidad. */
public record ApplicableRuleResponse(UUID id, UUID contractId, String ruleType, String scope, UUID scopeRef,
                                     JsonNode value, int priority, boolean stackable, int specificity) {

    public static ApplicableRuleResponse from(ContractRule rule, ObjectMapper mapper) {
        return new ApplicableRuleResponse(rule.getId(), rule.getContractId(), rule.getRuleType().name(),
                rule.getScope().name(), rule.getScopeRef(), ContractRuleResponse.readTree(mapper, rule.getValueJson()),
                rule.getPriority(), rule.isStackable(), rule.specificity());
    }
}

