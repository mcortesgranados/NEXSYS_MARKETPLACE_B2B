package com.nexsys.marketplace.identity.infra;

import com.nexsys.marketplace.identity.domain.Role;
import com.nexsys.marketplace.identity.domain.RoleRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

/** Adaptador JPA del puerto {@link RoleRepository}. */
@Repository
public class JpaRoleRepositoryAdapter implements RoleRepository {

    private final RoleJpaRepository jpa;

    public JpaRoleRepositoryAdapter(RoleJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Role save(Role role) {
        return jpa.saveAndFlush(role);
    }

    @Override
    public Optional<Role> findByCode(UUID tenantId, String code) {
        return jpa.findByTenantIdAndCode(tenantId, code);
    }
}
