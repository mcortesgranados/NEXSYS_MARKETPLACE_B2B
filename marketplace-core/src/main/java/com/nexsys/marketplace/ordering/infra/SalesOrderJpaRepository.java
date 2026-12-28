package com.nexsys.marketplace.ordering.infra;

import com.nexsys.marketplace.ordering.domain.SalesOrder;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

/** Detalle tecnico de persistencia de {@link SalesOrder}. */
public interface SalesOrderJpaRepository extends JpaRepository<SalesOrder, UUID> {

    /** Busqueda por id acotada al tenant (WF-13, defensa en profundidad ademas de la RLS). */
    Optional<SalesOrder> findByTenantIdAndId(UUID tenantId, UUID id);

    /** Orden de la version de cotizacion (WF-25); el indice unico parcial lo garantiza en la base. */
    Optional<SalesOrder> findByTenantIdAndQuoteVersionId(UUID tenantId, UUID quoteVersionId);

    /** Ordenes del tenant, mas recientes primero (listado FE-05); acotado al tenant, como el resto. */
    java.util.List<SalesOrder> findByTenantIdOrderByCreatedAtDesc(UUID tenantId);

    /** Orden duena de una linea (WF-28); acotada al tenant. */
    @org.springframework.data.jpa.repository.Query("select distinct o from SalesOrder o join o.lines l "
            + "where l.id = :lineId and o.tenantId = :tenantId")
    Optional<SalesOrder> findByTenantIdAndLineId(@org.springframework.data.repository.query.Param("tenantId") UUID tenantId,
                                                 @org.springframework.data.repository.query.Param("lineId") UUID lineId);
}
