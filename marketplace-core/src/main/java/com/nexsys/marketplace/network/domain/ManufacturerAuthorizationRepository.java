package com.nexsys.marketplace.network.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Puerto de persistencia de las autorizaciones de fabricante (WF-05). */
public interface ManufacturerAuthorizationRepository {

    ManufacturerAuthorization save(ManufacturerAuthorization authorization);

    Optional<ManufacturerAuthorization> findById(UUID tenantId, UUID id);

    /** Autorizaciones del partner en el fabricante (la RLS acota al tenant en PostgreSQL). */
    List<ManufacturerAuthorization> findByPartnerAndManufacturer(UUID partnerId, UUID manufacturerId);

    /** Autorizaciones del fabricante para un partner (o todas si partnerId es null). */
    List<ManufacturerAuthorization> findByManufacturer(UUID manufacturerId, UUID partnerId);

    boolean existsActiveDuplicate(UUID tenantId, UUID manufacturerId, UUID partnerId, AuthorizationType type,
                                  String territory, String segment);
}
