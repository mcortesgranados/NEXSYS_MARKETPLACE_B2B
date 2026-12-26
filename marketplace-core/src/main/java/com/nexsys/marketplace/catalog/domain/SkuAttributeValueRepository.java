package com.nexsys.marketplace.catalog.domain;

import java.util.List;
import java.util.UUID;

/** Puerto de persistencia de {@link SkuAttributeValue} (WF-10). */
public interface SkuAttributeValueRepository {

    List<SkuAttributeValue> saveAll(List<SkuAttributeValue> values);

    List<SkuAttributeValue> findBySkuId(UUID tenantId, UUID skuId);

    /** Borra los valores de atributo de un SKU (se reemplazan al editar sus atributos). */
    int deleteBySkuId(UUID tenantId, UUID skuId);
}
