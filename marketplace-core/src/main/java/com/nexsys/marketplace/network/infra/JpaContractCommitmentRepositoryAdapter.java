package com.nexsys.marketplace.network.infra;

import com.nexsys.marketplace.network.domain.ContractCommitment;
import com.nexsys.marketplace.network.domain.ContractCommitmentRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Adaptador JPA de {@link ContractCommitmentRepository} (WF-08). */
@Repository
public class JpaContractCommitmentRepositoryAdapter implements ContractCommitmentRepository {

    private final ContractCommitmentJpaRepository jpa;

    public JpaContractCommitmentRepositoryAdapter(ContractCommitmentJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public ContractCommitment save(ContractCommitment commitment) {
        return jpa.saveAndFlush(commitment);
    }

    @Override
    public Optional<ContractCommitment> findById(UUID tenantId, UUID id) {
        return jpa.findByTenantIdAndId(tenantId, id);
    }

    @Override
    public List<ContractCommitment> findByContractId(UUID tenantId, UUID contractId) {
        return jpa.findByTenantIdAndContractIdOrderByPeriodStartAsc(tenantId, contractId);
    }

    @Override
    public boolean existsByPeriod(UUID tenantId, UUID contractId, LocalDate periodStart) {
        return jpa.existsByTenantIdAndContractIdAndPeriodStart(tenantId, contractId, periodStart);
    }
}

