package com.nexsys.marketplace.audit.infra;

import com.nexsys.marketplace.audit.domain.AuditEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface AuditEventJpaRepository extends JpaRepository<AuditEvent, UUID> {

    long countByTenantId(UUID tenantId);
}
