package com.nexsys.marketplace.catalog.domain;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Resultado de la busqueda del catalogo (WF-11): la pagina de SKU, el total de coincidencias y las
 * facetas por atributo filtrable ({@code codigo -> valor normalizado -> recuento}) calculadas sobre el
 * <b>conjunto elegible</b> ya filtrado (un SKU no autorizado no aparece ni en {@code items} ni en
 * {@code facets}). Los recuentos no son disyuntivos: aplican todos los filtros de la consulta.
 */
public record CatalogSearchResult(
        List<CatalogSearchHit> hits,
        long totalElements,
        Map<String, Map<String, Long>> facets) {

    public CatalogSearchResult {
        hits = hits == null ? List.of() : List.copyOf(hits);
        Map<String, Map<String, Long>> copy = new LinkedHashMap<>();
        if (facets != null) {
            facets.forEach((code, values) -> copy.put(code, Collections.unmodifiableMap(new LinkedHashMap<>(values))));
        }
        facets = Collections.unmodifiableMap(copy);
    }

    public static CatalogSearchResult empty() {
        return new CatalogSearchResult(List.of(), 0, Map.of());
    }
}
