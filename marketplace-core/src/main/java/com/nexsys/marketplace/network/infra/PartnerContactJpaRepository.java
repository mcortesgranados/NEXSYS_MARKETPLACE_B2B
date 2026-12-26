package com.nexsys.marketplace.network.infra;

import com.nexsys.marketplace.network.domain.PartnerContact;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;



import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface PartnerContactJpaRepository extends JpaRepository<PartnerContact, UUID> {

    Optional<PartnerContact> findByTenantIdAndId(UUID tenantId, UUID id);

    List<PartnerContact> findByTenantIdAndPartnerIdOrderByNameAsc(UUID tenantId, UUID partnerId);

    boolean existsByTenantIdAndPartnerIdAndEmail(UUID tenantId, UUID partnerId, String email);

    @Transactional
    long deleteByTenantIdAndId(UUID tenantId, UUID id);
}

