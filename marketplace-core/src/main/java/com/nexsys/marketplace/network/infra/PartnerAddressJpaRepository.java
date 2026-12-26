package com.nexsys.marketplace.network.infra;

import com.nexsys.marketplace.network.domain.PartnerAddress;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

interface PartnerAddressJpaRepository extends JpaRepository<PartnerAddress, UUID> {

    List<PartnerAddress> findByTenantIdAndPartnerIdOrderByTypeAscCreatedAtDesc(UUID tenantId, UUID partnerId);
}

