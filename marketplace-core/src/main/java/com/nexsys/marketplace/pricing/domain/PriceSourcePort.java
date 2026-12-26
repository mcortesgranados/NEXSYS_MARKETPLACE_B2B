package com.nexsys.marketplace.pricing.domain;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

/**
 * Puerto de lectura del catalogo y la red comercial que necesita el calculo de precio (WF-15). El
 * adaptador JDBC vive en {@code pricing.infra} y consulta {@code sku}, {@code product},
 * {@code price_list}, {@code price_list_item}, {@code contract} y {@code partner} del tenant (con RLS).
 */
public interface PriceSourcePort {

    /** SKU del tenant que este {@code ACTIVE} en un producto {@code PUBLISHED}; vacio si no. */
    Optional<PricedSku> findPricedSku(UUID tenantId, UUID skuId);

    /** {@code true} si el partner existe en el tenant (la RLS oculta los de otro tenant). */
    boolean partnerExists(UUID tenantId, UUID partnerId);

    /** Contexto del SKU publicado para las reglas de precio (WF-16): SKU, producto, categoria y fabricante. */
    Optional<PriceContext> findPriceContext(UUID tenantId, UUID skuId, int quantity);

    /**
     * Precio de lista vigente en {@code asOf} para el SKU, el partner y la cantidad: lista de contrato
     * vigente del partner y fabricante -> lista por tier del partner -> lista publica; dentro de la lista,
     * el item del SKU con {@code minimum_quantity <= quantity} mas especifico (mayor cantidad minima,
     * termino coincidente, mayor prioridad). Vacio si no hay lista ni item que aplique.
     */
    Optional<PriceSource> resolvePriceSource(UUID tenantId, UUID partnerId, UUID skuId, int quantity,
                                            Integer termMonths, LocalDate asOf);
}
