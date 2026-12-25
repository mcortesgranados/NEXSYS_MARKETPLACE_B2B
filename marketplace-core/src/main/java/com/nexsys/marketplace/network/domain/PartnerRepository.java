package com.nexsys.marketplace.network.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Puerto de repositorio de {@link Partner}; el adaptador JPA vive en {@code network.infra}. */
public interface PartnerRepository {

    Optional<Partner> findById(UUID id);

    Partner save(Partner partner);

    List<Partner> findByTenantIdOrderByLegalName(UUID tenantId);

    Optional<Partner> findByTenantIdAndCode(UUID tenantId, String code);

    boolean existsByTenantIdAndCode(UUID tenantId, String code);
}
