package com.nexsys.marketplace.network.infra;

import com.nexsys.marketplace.network.domain.ContractCommitment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface ContractCommitmentJpaRepository extends JpaRepository<ContractCommitment, UUID> {

    Optional<ContractCommitment> findByTenantIdAndId(UUID tenantId, UUID id);

    List<ContractCommitment> findByTenantIdAndContractIdOrderByPeriodStartAsc(UUID tenantId, UUID contractId);

    boolean existsByTenantIdAndContractIdAndPeriodStart(UUID tenantId, UUID contractId, LocalDate periodStart);
}

