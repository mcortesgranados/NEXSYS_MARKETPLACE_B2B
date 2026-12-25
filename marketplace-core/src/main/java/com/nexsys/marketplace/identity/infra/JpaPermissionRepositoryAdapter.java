package com.nexsys.marketplace.identity.infra;

import com.nexsys.marketplace.identity.domain.Permission;
import com.nexsys.marketplace.identity.domain.PermissionRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

/** Adaptador JPA del puerto {@link PermissionRepository}. */
@Repository
public class JpaPermissionRepositoryAdapter implements PermissionRepository {

    private final PermissionJpaRepository jpa;

    public JpaPermissionRepositoryAdapter(PermissionJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Permission save(Permission permission) {
        return jpa.saveAndFlush(permission);
    }

    @Override
    public Optional<Permission> findByCode(UUID tenantId, String code) {
        return jpa.findByTenantIdAndCode(tenantId, code);
    }
}
