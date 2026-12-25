package com.nexsys.marketplace.identity.infra;

import com.nexsys.marketplace.identity.domain.ApiCredential;
import com.nexsys.marketplace.identity.domain.ApiCredentialRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

/** Adaptador JPA del puerto {@link ApiCredentialRepository}. */
@Repository
public class JpaApiCredentialRepositoryAdapter implements ApiCredentialRepository {

    private final ApiCredentialJpaRepository jpa;

    public JpaApiCredentialRepositoryAdapter(ApiCredentialJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public ApiCredential save(ApiCredential credential) {
        return jpa.saveAndFlush(credential);
    }

    @Override
    public Optional<ApiCredential> findById(UUID tenantId, UUID id) {
        return jpa.findByTenantIdAndId(tenantId, id);
    }
}
