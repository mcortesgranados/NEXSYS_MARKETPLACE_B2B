package com.nexsys.marketplace.network.domain;

import java.util.List;
import java.util.UUID;

/** Puerto de persistencia de direcciones de partner (WF-07). No hay borrado ni modificacion: son inmutables. */
public interface PartnerAddressRepository {

    PartnerAddress save(PartnerAddress address);

    List<PartnerAddress> findByPartnerId(UUID tenantId, UUID partnerId);
}

