package com.nexsys.marketplace.audit.infra;

import com.nexsys.marketplace.audit.domain.AuditEvent;
import com.nexsys.marketplace.audit.domain.AuditRepository;
import com.nexsys.marketplace.shared.domain.PageResult;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public class JpaAuditRepositoryAdapter implements AuditRepository {

    private final AuditEventJpaRepository jpa;

    public JpaAuditRepositoryAdapter(AuditEventJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public AuditEvent append(AuditEvent event) {
        return jpa.saveAndFlush(event);
    }

    @Override
    public long countByTenant(UUID tenantId) {
        return jpa.countByTenantId(tenantId);
    }

    @Override
    public List<AuditEvent> findChain(UUID tenantId) {
        return jpa.findChain(tenantId);
    }

    @Override
    public PageResult<AuditEvent> search(UUID tenantId, String resourceType, UUID resourceId, int page, int size) {
        Page<AuditEvent> result = jpa.search(tenantId, resourceType, resourceId, PageRequest.of(page, size));
        return new PageResult<>(result.getContent(), result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages());
    }
}
