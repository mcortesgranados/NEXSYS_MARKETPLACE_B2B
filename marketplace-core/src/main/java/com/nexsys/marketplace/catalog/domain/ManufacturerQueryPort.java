package com.nexsys.marketplace.catalog.domain;

import java.util.UUID;

/**
 * Consulta de solo lectura sobre fabricantes que necesita el catalogo (WF-10): el fabricante es una tabla
 * de referencia global sin RLS. El puerto vive en {@code catalog.domain} y su adaptador en
 * {@code catalog.infra} para no importar otro contexto (PKG-02).
 */
public interface ManufacturerQueryPort {

    boolean existsActive(UUID manufacturerId);
}
