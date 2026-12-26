package com.nexsys.marketplace.network.infra;

import com.nexsys.marketplace.network.domain.ContractRule;
import com.nexsys.marketplace.network.domain.ContractRuleRepository;
import com.nexsys.marketplace.network.domain.ContractRuleType;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

/** Adaptador JPA de {@link ContractRuleRepository} (WF-08). */
@Repository
public class JpaContractRuleRepositoryAdapter implements ContractRuleRepository {

    private final ContractRuleJpaRepository jpa;

    public JpaContractRuleRepositoryAdapter(ContractRuleJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public ContractRule save(ContractRule rule) {
        return jpa.saveAndFlush(rule);
    }

    @Override
    public List<ContractRule> findByContractId(UUID tenantId, UUID contractId) {
        return jpa.findByTenantIdAndContractIdOrderByPriorityAsc(tenantId, contractId);
    }

    @Override
    public boolean existsByTypeAndPriority(UUID tenantId, UUID contractId, ContractRuleType ruleType, int priority) {
        return jpa.existsByTenantIdAndContractIdAndRuleTypeAndPriority(tenantId, contractId, ruleType, priority);
    }
}

