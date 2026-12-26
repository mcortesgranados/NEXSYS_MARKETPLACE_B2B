package com.nexsys.marketplace.network.domain;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Puerto de persistencia de contratos (WF-08). */
public interface ContractRepository {

    Contract save(Contract contract);

    Optional<Contract> findById(UUID tenantId, UUID id);

    List<Contract> findByPartnerAndManufacturer(UUID partnerId, UUID manufacturerId);

    List<Contract> findByPartner(UUID tenantId, UUID partnerId);

    List<Contract> findAll(UUID tenantId);

    boolean existsByCode(UUID tenantId, String code);

    /** Contratos ACTIVE del tenant con {@code validTo} anterior a la fecha (para vencer). */
    List<Contract> findActiveDue(UUID tenantId, LocalDate today);
}

