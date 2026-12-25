package com.nexsys.marketplace.identity.infra;

import com.nexsys.marketplace.identity.domain.AccessPolicy;
import com.nexsys.marketplace.identity.domain.AccessPolicyRepository;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Adaptador JPA del puerto {@link AccessPolicyRepository} (WF-13). Filtra siempre por el tenant que
 * viene del contexto del token, ademas de la RLS de {@code access_policy}: en H2 (sin RLS) el filtro
 * explicito da el mismo comportamiento que en PostgreSQL.
 */
@Repository
public class JpaAccessPolicyRepositoryAdapter implements AccessPolicyRepository {

    private final AccessPolicyJpaRepository jpa;

    public JpaAccessPolicyRepositoryAdapter(AccessPolicyJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public AccessPolicy save(AccessPolicy policy) {
        return jpa.saveAndFlush(policy);
    }

    @Override
    public List<AccessPolicy> findEffective(UUID tenantId, String resource, String action, Instant at) {
        return jpa.findEffective(tenantId, resource, action, at);
    }

    @Override
    public List<AccessPolicy> findAll(UUID tenantId) {
        return jpa.findByTenantIdOrderByCreatedAtAsc(tenantId);
    }

    @Override
    public Optional<AccessPolicy> findById(UUID tenantId, UUID id) {
        return jpa.findByTenantIdAndId(tenantId, id);
    }
}
