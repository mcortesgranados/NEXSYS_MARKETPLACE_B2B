package com.nexsys.marketplace.network.infra;

import com.nexsys.marketplace.network.domain.Contract;
import com.nexsys.marketplace.network.domain.ContractStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface ContractJpaRepository extends JpaRepository<Contract, UUID> {

    Optional<Contract> findByTenantIdAndId(UUID tenantId, UUID id);

    List<Contract> findByPartnerIdAndManufacturerIdOrderByValidFromDesc(UUID partnerId, UUID manufacturerId);

    List<Contract> findByTenantIdOrderByValidFromDesc(UUID tenantId);

    List<Contract> findByTenantIdAndPartnerIdOrderByValidFromDesc(UUID tenantId, UUID partnerId);

    boolean existsByTenantIdAndCode(UUID tenantId, String code);

    List<Contract> findByTenantIdAndStatusAndValidToBefore(UUID tenantId, ContractStatus status, LocalDate validTo);
}

