package com.nexsys.marketplace.identity.infra;

import com.nexsys.marketplace.identity.domain.AccessPolicy;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface AccessPolicyJpaRepository extends JpaRepository<AccessPolicy, UUID> {

    @Query("""
            select p from AccessPolicy p
            where p.tenantId = :tenantId and p.resource = :resource and p.action = :action
              and p.enabled = true
              and (p.validFrom is null or p.validFrom <= :at)
              and (p.validTo is null or p.validTo > :at)
            order by p.priority desc, p.createdAt asc
            """)
    List<AccessPolicy> findEffective(@Param("tenantId") UUID tenantId, @Param("resource") String resource,
                                     @Param("action") String action, @Param("at") Instant at);

    List<AccessPolicy> findByTenantIdOrderByCreatedAtAsc(UUID tenantId);

    Optional<AccessPolicy> findByTenantIdAndId(UUID tenantId, UUID id);
}
