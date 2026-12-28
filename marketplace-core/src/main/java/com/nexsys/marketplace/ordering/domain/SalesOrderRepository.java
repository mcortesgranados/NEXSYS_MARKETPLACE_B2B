package com.nexsys.marketplace.ordering.domain;

import java.util.Optional;
import java.util.UUID;

/** Puerto de repositorio de {@link SalesOrder}; el adaptador JPA vive en {@code ordering.infra}. */
public interface SalesOrderRepository {

    Optional<SalesOrder> findById(UUID id);

    SalesOrder save(SalesOrder order);

    /** Inserta y hace flush en el acto: la conversion necesita ver el choque del indice unico (WF-25). */
    SalesOrder saveAndFlush(SalesOrder order);

    /** Orden a la que pertenece una linea (WF-28: el consumidor de InventoryReserved trae el lineId). */
    Optional<SalesOrder> findByLineId(UUID orderLineId);

    /** Orden creada desde una version de cotizacion (WF-25); vacio si aun no se convirtio. */
    Optional<SalesOrder> findByQuoteVersionId(UUID quoteVersionId);

    /** Ordenes del tenant, mas recientes primero (listado FE-05). */
    java.util.List<SalesOrder> findByTenantIdOrderByCreatedAtDesc(UUID tenantId);
}
