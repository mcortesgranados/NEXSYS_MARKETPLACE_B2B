package com.nexsys.marketplace.network.infra;

import com.nexsys.marketplace.network.domain.Partner;
import com.nexsys.marketplace.network.domain.PartnerRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class JpaPartnerRepositoryAdapter implements PartnerRepository {

    private final PartnerJpaRepository jpa;

    public JpaPartnerRepositoryAdapter(PartnerJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Optional<Partner> findById(UUID id) {
        return jpa.findById(id);
    }

    @Override
    public Partner save(Partner partner) {
        return jpa.save(partner);
    }

    @Override
    public List<Partner> findByTenantIdOrderByLegalName(UUID tenantId) {
        return jpa.findByTenantIdOrderByLegalNameAsc(tenantId);
    }

    @Override
    public Optional<Partner> findByTenantIdAndCode(UUID tenantId, String code) {
        return jpa.findByTenantIdAndCode(tenantId, code);
    }

    @Override
    public boolean existsByTenantIdAndCode(UUID tenantId, String code) {
        return jpa.existsByTenantIdAndCode(tenantId, code);
    }
}
