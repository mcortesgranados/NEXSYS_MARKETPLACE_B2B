package com.nexsys.marketplace.network.infra;

import com.nexsys.marketplace.network.domain.Certification;
import com.nexsys.marketplace.network.domain.CertificationRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

/** Adaptador JPA de {@link CertificationRepository} (WF-05). */
@Repository
public class JpaCertificationRepositoryAdapter implements CertificationRepository {

    private final CertificationJpaRepository jpa;

    public JpaCertificationRepositoryAdapter(CertificationJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Certification save(Certification certification) {
        return jpa.saveAndFlush(certification);
    }

    @Override
    public List<Certification> findByPartnerAndManufacturer(UUID partnerId, UUID manufacturerId) {
        return jpa.findByPartnerIdAndManufacturerIdOrderByValidToDesc(partnerId, manufacturerId);
    }

    @Override
    public boolean existsByCode(UUID tenantId, UUID partnerId, UUID manufacturerId, String code) {
        return jpa.existsByTenantIdAndPartnerIdAndManufacturerIdAndCode(tenantId, partnerId, manufacturerId, code);
    }
}
