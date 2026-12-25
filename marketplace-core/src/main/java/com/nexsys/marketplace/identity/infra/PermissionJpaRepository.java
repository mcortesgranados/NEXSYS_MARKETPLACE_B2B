package com.nexsys.marketplace.identity.infra;

import com.nexsys.marketplace.identity.domain.Permission;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

interface PermissionJpaRepository extends JpaRepository<Permission, UUID> {

    Optional<Permission> findByTenantIdAndCode(UUID tenantId, String code);
}
