package com.nexsys.marketplace.tenancy.infra;

import com.nexsys.marketplace.tenancy.domain.Tenant;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

/** Detalle tecnico: Spring Data sobre la entidad JPA. No es el puerto que usa la aplicacion. */
public interface TenantJpaRepository extends JpaRepository<Tenant, UUID> {

    boolean existsByCode(String code);
}
