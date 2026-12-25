package com.nexsys.marketplace.tenancy.domain;

import java.util.Optional;
import java.util.UUID;

/**
 * Puerto de repositorio del agregado {@link Tenant}. Vive en el dominio sin conocer Spring Data;
 * el adaptador JPA esta en {@code tenancy.infra}.
 *
 * <p>No existe listado global de tenants: con RLS activa, un tenant no puede enumerar a los demas.
 * El listado de plataforma vuelve en E4/WF-12 con el rol platform-admin y su audiencia.</p>
 */
public interface TenantRepository {

    Optional<Tenant> findById(UUID id);

    boolean existsByCode(String code);

    Tenant save(Tenant tenant);
}
