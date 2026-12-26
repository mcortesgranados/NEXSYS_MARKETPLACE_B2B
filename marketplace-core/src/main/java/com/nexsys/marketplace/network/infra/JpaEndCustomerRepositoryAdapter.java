package com.nexsys.marketplace.network.infra;

import com.nexsys.marketplace.network.domain.EndCustomer;
import com.nexsys.marketplace.network.domain.EndCustomerRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Adaptador JPA de {@link EndCustomerRepository} (WF-07) por el tenant del contexto. */
@Repository
public class JpaEndCustomerRepositoryAdapter implements EndCustomerRepository {

    private final EndCustomerJpaRepository jpa;

    public JpaEndCustomerRepositoryAdapter(EndCustomerJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public EndCustomer save(EndCustomer endCustomer) {
        return jpa.saveAndFlush(endCustomer);
    }

    @Override
    public Optional<EndCustomer> findById(UUID tenantId, UUID id) {
        return jpa.findByTenantIdAndId(tenantId, id);
    }

    @Override
    public List<EndCustomer> findAll(UUID tenantId) {
        return jpa.findByTenantIdOrderByLegalNameAsc(tenantId);
    }

    @Override
    public List<EndCustomer> findByResellerId(UUID tenantId, UUID resellerId) {
        return jpa.findByTenantIdAndResellerIdOrderByLegalNameAsc(tenantId, resellerId);
    }

    @Override
    public boolean existsByResellerAndTaxId(UUID tenantId, UUID resellerId, String taxId) {
        return jpa.existsByTenantIdAndResellerIdAndTaxId(tenantId, resellerId, taxId);
    }
}

