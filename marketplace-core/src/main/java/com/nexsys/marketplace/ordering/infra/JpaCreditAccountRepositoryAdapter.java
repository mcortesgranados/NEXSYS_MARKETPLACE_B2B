package com.nexsys.marketplace.ordering.infra;

import com.nexsys.marketplace.ordering.domain.CreditAccount;
import com.nexsys.marketplace.ordering.domain.CreditAccountRepository;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Adaptador JPA del libro de cupo (WF-27): acota siempre al tenant del contexto. */
@Repository
public class JpaCreditAccountRepositoryAdapter implements CreditAccountRepository {

    private final CreditAccountJpaRepository jpa;

    public JpaCreditAccountRepositoryAdapter(CreditAccountJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public CreditAccount save(CreditAccount account) {
        return jpa.save(account);
    }

    @Override
    public Optional<CreditAccount> findForUpdate(UUID tenantId, UUID partnerId, String currency) {
        return jpa.findForUpdate(tenantId, partnerId, currency);
    }

    @Override
    public Optional<CreditAccount> findAnyByPartner(UUID tenantId, UUID partnerId) {
        return jpa.findFirstByTenantIdAndPartnerIdOrderByCreatedAtAsc(tenantId, partnerId);
    }

    @Override
    public Optional<CreditAccount> findByPartnerAndCurrency(UUID tenantId, UUID partnerId, String currency) {
        return jpa.findByTenantIdAndPartnerIdAndCurrency(tenantId, partnerId, currency);
    }

    @Override
    public List<CreditAccount> findByPartner(UUID tenantId, UUID partnerId) {
        return jpa.findByTenantIdAndPartnerIdOrderByCurrencyAsc(tenantId, partnerId);
    }

    @Override
    public List<CreditAccount> findAllByTenant(UUID tenantId) {
        return jpa.findByTenantIdOrderByPartnerIdAscCurrencyAsc(TenantContextHolder.require());
    }
}
