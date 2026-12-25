package com.nexsys.marketplace.ordering.infra;

import com.nexsys.marketplace.ordering.domain.SalesOrder;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

/** Detalle tecnico de persistencia de {@link SalesOrder}. */
public interface SalesOrderJpaRepository extends JpaRepository<SalesOrder, UUID> {

    /** Busqueda por id acotada al tenant (WF-13, defensa en profundidad ademas de la RLS). */
    Optional<SalesOrder> findByTenantIdAndId(UUID tenantId, UUID id);
}
