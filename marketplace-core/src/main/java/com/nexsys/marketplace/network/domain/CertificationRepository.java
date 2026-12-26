package com.nexsys.marketplace.network.domain;

import java.util.List;
import java.util.UUID;

/** Puerto de persistencia de las certificaciones (WF-05). */
public interface CertificationRepository {

    Certification save(Certification certification);

    List<Certification> findByPartnerAndManufacturer(UUID partnerId, UUID manufacturerId);

    boolean existsByCode(UUID tenantId, UUID partnerId, UUID manufacturerId, String code);
}
