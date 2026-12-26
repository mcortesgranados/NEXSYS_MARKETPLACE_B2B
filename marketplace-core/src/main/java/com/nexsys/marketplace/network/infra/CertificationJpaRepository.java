package com.nexsys.marketplace.network.infra;

import com.nexsys.marketplace.network.domain.Certification;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

interface CertificationJpaRepository extends JpaRepository<Certification, UUID> {

    List<Certification> findByPartnerIdAndManufacturerIdOrderByValidToDesc(UUID partnerId, UUID manufacturerId);

    boolean existsByTenantIdAndPartnerIdAndManufacturerIdAndCode(UUID tenantId, UUID partnerId, UUID manufacturerId,
                                                                 String code);
}
