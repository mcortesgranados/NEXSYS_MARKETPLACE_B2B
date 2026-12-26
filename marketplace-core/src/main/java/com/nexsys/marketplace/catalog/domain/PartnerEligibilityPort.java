package com.nexsys.marketplace.catalog.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Puerto de lectura de la red comercial que necesita la busqueda del catalogo (WF-11). El adaptador JDBC
 * vive en {@code catalog.infra} y consulta {@code partner}, {@code manufacturer_authorization} y
 * {@code contract} del tenant (con RLS): el catalogo no depende de las clases de {@code network} (PKG-02).
 */
public interface PartnerEligibilityPort {

    /** Partner del tenant, o vacio si no existe en el (la RLS oculta los de otro tenant). */
    Optional<PartnerSnapshot> findPartner(UUID tenantId, UUID partnerId);

    /** Autorizaciones de fabricante del partner (todas, ACTIVE y REVOKED; el predicado es del dominio). */
    List<PartnerAuthorizationSnapshot> findAuthorizations(UUID tenantId, UUID partnerId);

    /** Contratos del partner (todos los estados; el predicado es del dominio). */
    List<PartnerContractSnapshot> findContracts(UUID tenantId, UUID partnerId);
}
