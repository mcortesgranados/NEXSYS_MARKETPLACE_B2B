package com.nexsys.marketplace.network.infra;

import com.nexsys.marketplace.network.domain.PartnerAddress;
import com.nexsys.marketplace.network.domain.PartnerAddressRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

/** Adaptador JPA de {@link PartnerAddressRepository} (WF-07) por el tenant del contexto. */
@Repository
public class JpaPartnerAddressRepositoryAdapter implements PartnerAddressRepository {

    private final PartnerAddressJpaRepository jpa;

    public JpaPartnerAddressRepositoryAdapter(PartnerAddressJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public PartnerAddress save(PartnerAddress address) {
        return jpa.saveAndFlush(address);
    }

    @Override
    public List<PartnerAddress> findByPartnerId(UUID tenantId, UUID partnerId) {
        return jpa.findByTenantIdAndPartnerIdOrderByTypeAscCreatedAtDesc(tenantId, partnerId);
    }
}

