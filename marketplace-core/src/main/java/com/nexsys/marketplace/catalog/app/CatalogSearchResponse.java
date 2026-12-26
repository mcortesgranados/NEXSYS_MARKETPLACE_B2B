package com.nexsys.marketplace.catalog.app;

import java.util.List;
import java.util.Map;

/**
 * Respuesta de {@code GET /api/v1/catalog/search} (WF-11): una pagina de SKU elegibles para el partner,
 * el total de coincidencias con los filtros ({@code totalElements} / {@code totalPages}), el total de SKU
 * elegibles del partner sin aplicar filtros ({@code eligibleCount}) y las facetas por atributo filtrable
 * ({@code codigo -> valor normalizado -> recuento}) calculadas sobre el conjunto elegible y filtrado.
 */
public record CatalogSearchResponse(
        List<CatalogSearchItemResponse> items,
        int page,
        int size,
        long totalElements,
        int totalPages,
        long eligibleCount,
        Map<String, Map<String, Long>> facets) {

    public static CatalogSearchResponse of(List<CatalogSearchItemResponse> items, int page, int size,
                                           long totalElements, long eligibleCount,
                                           Map<String, Map<String, Long>> facets) {
        int totalPages = size <= 0 ? 0 : (int) ((totalElements + size - 1) / size);
        return new CatalogSearchResponse(items, page, size, totalElements, totalPages, eligibleCount, facets);
    }
}
