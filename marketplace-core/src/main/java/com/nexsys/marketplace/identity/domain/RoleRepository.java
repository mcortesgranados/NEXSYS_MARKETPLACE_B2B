package com.nexsys.marketplace.identity.domain;

import java.util.Optional;
import java.util.UUID;

/** Puerto de persistencia de {@link Role} (WF-12); el codigo es unico por tenant. */
public interface RoleRepository {

    Role save(Role role);

    Optional<Role> findByCode(UUID tenantId, String code);
}
