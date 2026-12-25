package com.nexsys.marketplace.identity.infra;

import com.nexsys.marketplace.identity.domain.UserAccount;
import com.nexsys.marketplace.identity.domain.UserAccountRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

/** Adaptador JPA del puerto {@link UserAccountRepository}. */
@Repository
public class JpaUserAccountRepositoryAdapter implements UserAccountRepository {

    private final UserAccountJpaRepository jpa;

    public JpaUserAccountRepositoryAdapter(UserAccountJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public UserAccount save(UserAccount user) {
        return jpa.saveAndFlush(user);
    }

    @Override
    public Optional<UserAccount> findById(UUID tenantId, UUID id) {
        return jpa.findByTenantIdAndId(tenantId, id);
    }

    @Override
    public Optional<UserAccount> findBySubject(UUID tenantId, String idpSubject) {
        return jpa.findByTenantIdAndIdpSubject(tenantId, idpSubject);
    }

    @Override
    public boolean existsByEmail(UUID tenantId, String email) {
        return jpa.existsByTenantIdAndEmail(tenantId, email);
    }
}
