package com.nexsys.marketplace.audit.infra;

import com.nexsys.marketplace.audit.domain.AuditChainHead;
import com.nexsys.marketplace.audit.domain.AuditChainHeadRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public class JpaAuditChainHeadRepositoryAdapter implements AuditChainHeadRepository {

    private final AuditChainHeadJpaRepository jpa;

    public JpaAuditChainHeadRepositoryAdapter(AuditChainHeadJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Optional<AuditChainHead> lockByTenantId(UUID tenantId) {
        return jpa.lockByTenantId(tenantId);
    }

    @Override
    public Optional<AuditChainHead> findByTenantId(UUID tenantId) {
        return jpa.findById(tenantId);
    }

    @Override
    public AuditChainHead save(AuditChainHead head) {
        return jpa.saveAndFlush(head);
    }
}
