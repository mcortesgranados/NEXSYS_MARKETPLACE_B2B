package com.nexsys.marketplace.network.domain;

import java.util.List;
import java.util.UUID;

/** Puerto de persistencia de reglas de contrato (WF-08). */
public interface ContractRuleRepository {

    ContractRule save(ContractRule rule);

    List<ContractRule> findByContractId(UUID tenantId, UUID contractId);

    boolean existsByTypeAndPriority(UUID tenantId, UUID contractId, ContractRuleType ruleType, int priority);
}

