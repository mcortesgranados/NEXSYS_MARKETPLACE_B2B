package com.nexsys.marketplace.network.domain;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Puerto de persistencia de compromisos de contrato (WF-08). */
public interface ContractCommitmentRepository {

    ContractCommitment save(ContractCommitment commitment);

    Optional<ContractCommitment> findById(UUID tenantId, UUID id);

    List<ContractCommitment> findByContractId(UUID tenantId, UUID contractId);

    boolean existsByPeriod(UUID tenantId, UUID contractId, LocalDate periodStart);
}

