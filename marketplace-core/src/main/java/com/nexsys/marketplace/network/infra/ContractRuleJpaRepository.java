package com.nexsys.marketplace.network.infra;

import com.nexsys.marketplace.network.domain.ContractRule;
import com.nexsys.marketplace.network.domain.ContractRuleType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

interface ContractRuleJpaRepository extends JpaRepository<ContractRule, UUID> {

    List<ContractRule> findByTenantIdAndContractIdOrderByPriorityAsc(UUID tenantId, UUID contractId);

    boolean existsByTenantIdAndContractIdAndRuleTypeAndPriority(UUID tenantId, UUID contractId,
                                                               ContractRuleType ruleType, int priority);
}

