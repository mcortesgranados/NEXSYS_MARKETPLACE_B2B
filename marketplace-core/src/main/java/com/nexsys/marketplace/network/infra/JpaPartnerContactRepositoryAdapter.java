package com.nexsys.marketplace.network.infra;

import com.nexsys.marketplace.network.domain.PartnerContact;
import com.nexsys.marketplace.network.domain.PartnerContactRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Adaptador JPA de {@link PartnerContactRepository} (WF-07). */
@Repository
public class JpaPartnerContactRepositoryAdapter implements PartnerContactRepository {

    private final PartnerContactJpaRepository jpa;

    public JpaPartnerContactRepositoryAdapter(PartnerContactJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public PartnerContact save(PartnerContact contact) {
        return jpa.saveAndFlush(contact);
    }

    @Override
    public Optional<PartnerContact> findById(UUID tenantId, UUID id) {
        return jpa.findByTenantIdAndId(tenantId, id);
    }

    @Override
    public List<PartnerContact> findByPartnerId(UUID tenantId, UUID partnerId) {
        return jpa.findByTenantIdAndPartnerIdOrderByNameAsc(tenantId, partnerId);
    }

    @Override
    @Transactional
    public boolean delete(UUID tenantId, UUID id) {
        return jpa.deleteByTenantIdAndId(tenantId, id) > 0;
    }

    @Override
    public boolean existsByEmail(UUID tenantId, UUID partnerId, String email) {
        return jpa.existsByTenantIdAndPartnerIdAndEmail(tenantId, partnerId, email);
    }
}

