package com.nexsys.marketplace.audit.infra;

import com.nexsys.marketplace.audit.domain.AuditEvent;
import com.nexsys.marketplace.audit.domain.AuditRepository;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public class JpaAuditRepositoryAdapter implements AuditRepository {

    private final AuditEventJpaRepository jpa;

    public JpaAuditRepositoryAdapter(AuditEventJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public AuditEvent append(AuditEvent event) {
        return jpa.save(event);
    }

    @Override
    public long countByTenant(UUID tenantId) {
        return jpa.countByTenantId(tenantId);
    }
}
