package com.nexsys.marketplace.network.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Puerto de persistencia de contactos de partner (WF-07). */
public interface PartnerContactRepository {

    PartnerContact save(PartnerContact contact);

    Optional<PartnerContact> findById(UUID tenantId, UUID id);

    List<PartnerContact> findByPartnerId(UUID tenantId, UUID partnerId);

    /** Borra el contacto del tenant; {@code false} si no existia. */
    boolean delete(UUID tenantId, UUID id);

    boolean existsByEmail(UUID tenantId, UUID partnerId, String email);
}

