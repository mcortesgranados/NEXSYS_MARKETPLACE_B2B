package com.nexsys.marketplace.logistics.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Puerto de repositorio de {@link Serial}; el adaptador JPA vive en {@code logistics.infra}. */
public interface SerialRepository {

    Optional<Serial> findById(UUID id);

    Optional<Serial> findBySerialNumber(String serialNumber);

    List<Serial> findBySkuId(UUID skuId);

    List<Serial> findByTenantIdOrderByCreatedAtDesc(UUID tenantId);

    Serial save(Serial serial);

    /** Guarda en lote y hace flush: el indice unico de {@code active_shipment_id} se manifiesta aqui. */
    List<Serial> saveAllAndFlush(List<Serial> serials);
}
