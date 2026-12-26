package com.nexsys.marketplace.network.infra;

import com.nexsys.marketplace.network.domain.Contract;
import com.nexsys.marketplace.network.domain.ContractRepository;
import com.nexsys.marketplace.network.domain.ContractStatus;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Adaptador JPA de {@link ContractRepository} (WF-08). */
@Repository
public class JpaContractRepositoryAdapter implements ContractRepository {

    private final ContractJpaRepository jpa;

    public JpaContractRepositoryAdapter(ContractJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Contract save(Contract contract) {
        return jpa.saveAndFlush(contract);
    }

    @Override
    public Optional<Contract> findById(UUID tenantId, UUID id) {
        return jpa.findByTenantIdAndId(tenantId, id);
    }

    @Override
    public List<Contract> findByPartnerAndManufacturer(UUID partnerId, UUID manufacturerId) {
        return jpa.findByPartnerIdAndManufacturerIdOrderByValidFromDesc(partnerId, manufacturerId);
    }

    @Override
    public List<Contract> findByPartner(UUID tenantId, UUID partnerId) {
        return jpa.findByTenantIdAndPartnerIdOrderByValidFromDesc(tenantId, partnerId);
    }

    @Override
    public List<Contract> findAll(UUID tenantId) {
        return jpa.findByTenantIdOrderByValidFromDesc(tenantId);
    }

    @Override
    public boolean existsByCode(UUID tenantId, String code) {
        return jpa.existsByTenantIdAndCode(tenantId, code);
    }

    @Override
    public List<Contract> findActiveDue(UUID tenantId, LocalDate today) {
        return jpa.findByTenantIdAndStatusAndValidToBefore(tenantId, ContractStatus.ACTIVE, today);
    }
}

