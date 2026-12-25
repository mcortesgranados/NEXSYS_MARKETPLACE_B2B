package com.nexsys.marketplace.audit.infra;

import com.nexsys.marketplace.audit.domain.AuditEvent;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface AuditEventJpaRepository extends JpaRepository<AuditEvent, UUID> {

    long countByTenantId(UUID tenantId);

    /** Cadena completa del tenant en orden de secuencia (solo eventos encadenados). */
    @Query("""
            select e from AuditEvent e
            where e.tenantId = :tenantId and e.sequence is not null
            order by e.sequence asc
            """)
    List<AuditEvent> findChain(@Param("tenantId") UUID tenantId);

    @Query("""
            select e from AuditEvent e
            where e.tenantId = :tenantId
              and (:resourceType is null or e.resourceType = :resourceType)
              and (:resourceId is null or e.resourceId = :resourceId)
            order by e.occurredAt desc, e.sequence desc
            """)
    Page<AuditEvent> search(@Param("tenantId") UUID tenantId, @Param("resourceType") String resourceType,
                            @Param("resourceId") UUID resourceId, Pageable pageable);
}
