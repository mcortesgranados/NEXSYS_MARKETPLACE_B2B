package com.nexsys.marketplace.identity.domain;

import java.util.Optional;
import java.util.UUID;

/** Puerto de persistencia de {@link Permission} (WF-12); el codigo es unico por tenant. */
public interface PermissionRepository {

    Permission save(Permission permission);

    Optional<Permission> findByCode(UUID tenantId, String code);
}
