package com.nexsys.marketplace.logistics.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Puerto de repositorio de {@link Shipment}; el adaptador JPA vive en {@code logistics.infra}. */
public interface ShipmentRepository {

    Optional<Shipment> findById(UUID id);

    Shipment save(Shipment shipment);

    /** Inserta y hace flush en el acto: el choque del indice unico de seriales se ve aqui (WF-38). */
    Shipment saveAndFlush(Shipment shipment);

    List<Shipment> findByOrderId(UUID orderId);

    /** Envios del tenant, mas recientes primero (listado). */
    List<Shipment> findByTenantIdOrderByCreatedAtDesc(UUID tenantId);

    /** True si la orden tiene al menos un envio con despacho ({@code shipped_at} registrado). */
    boolean existsDispatchedByOrderId(UUID orderId);
}
