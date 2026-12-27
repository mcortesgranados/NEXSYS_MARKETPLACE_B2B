package com.nexsys.marketplace.catalog.infra;

import com.nexsys.marketplace.catalog.domain.CatalogSearchHit;
import com.nexsys.marketplace.catalog.domain.CatalogSearchPort;
import com.nexsys.marketplace.catalog.domain.CatalogSearchQuery;
import com.nexsys.marketplace.catalog.domain.CatalogSearchResult;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Adaptador JDBC de {@link CatalogSearchPort} (WF-11). Consulta SKU {@code ACTIVE} de productos
 * {@code PUBLISHED} de los fabricantes elegibles para el partner:
 *
 * <ul>
 *   <li>{@code q}: cada token normalizado debe aparecer en {@code product.search_text} con
 *       {@code LIKE '%token%'} (indice GIN trigram {@code idx_product_search_text_trgm} de {@code V7_2}).</li>
 *   <li>{@code attrs}: por cada par codigo=valor normalizado, {@code exists} sobre
 *       {@code sku_attribute_value} del SKU unido a {@code product_attribute} por codigo (indice
 *       {@code idx_sku_attribute_value_lookup}).</li>
 *   <li>{@code categoryId}: el path materializado de la categoria y su subarbol ({@code path = X OR
 *       path LIKE 'X/%'}).</li>
 *   <li>{@code manufacturerId}: filtro directo adicional.</li>
 * </ul>
 *
 * <p>Las facetas son por atributo {@code filterable} ({@code codigo -> valor normalizado -> recuento})
 * sobre el mismo conjunto filtrado y elegible; se ordenan por codigo y recuento descendente. Si el
 * conjunto de fabricantes elegibles esta vacio se devuelve {@link CatalogSearchResult#empty()} sin tocar
 * la base.</p>
 */
@Repository
public class JdbcCatalogSearchAdapter implements CatalogSearchPort {

    private static final String FROM_CLAUSE = """
            from sku s
            join product p on p.tenant_id = s.tenant_id and p.id = s.product_id
            left join category c on c.tenant_id = p.tenant_id and c.id = p.category_id
            """;

    private static final String BASE_PREDICATE = """
            s.tenant_id = :tenantId
              and s.status = 'ACTIVE'
              and p.status = 'PUBLISHED'
              and p.manufacturer_id in (:manufacturers)
            """;

    private static final String HIT_COLUMNS = """
            select s.id as sku_id, s.sku_code, s.name as sku_name, s.uom, s.license_type, s.term_months,
                   p.id as product_id, p.name as product_name, p.type as product_type, p.catalog_id,
                   p.manufacturer_id, p.category_id, c.name as category_name
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public JdbcCatalogSearchAdapter(JdbcTemplate jdbc) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
    }

    @Override
    public CatalogSearchResult search(CatalogSearchQuery query, Set<UUID> eligibleManufacturerIds) {
        if (eligibleManufacturerIds == null || eligibleManufacturerIds.isEmpty()) {
            return CatalogSearchResult.empty();
        }
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("tenantId", query.tenantId())
                .addValue("manufacturers", eligibleManufacturerIds);
        String predicate = predicate(query, params);

        Long total = jdbc.queryForObject(
                "select count(*) " + FROM_CLAUSE + " where " + predicate, params, Long.class);
        long totalElements = total == null ? 0 : total;
        if (totalElements == 0) {
            return CatalogSearchResult.empty();
        }

        params.addValue("limit", query.size()).addValue("offset", query.offset());
        List<CatalogSearchHit> rows = jdbc.query(
                HIT_COLUMNS + FROM_CLAUSE + " where " + predicate + " order by p.name asc, s.sku_code asc"
                        + " limit :limit offset :offset",
                params,
                (rs, rowNum) -> new CatalogSearchHit(
                        rs.getObject(1, UUID.class),
                        rs.getString(2),
                        rs.getString(3),
                        rs.getString(4),
                        rs.getString(5),
                        rs.getObject(6, Integer.class),
                        rs.getObject(7, UUID.class),
                        rs.getString(8),
                        rs.getString(9),
                        rs.getObject(10, UUID.class),
                        rs.getObject(11, UUID.class),
                        rs.getObject(12, UUID.class),
                        rs.getString(13),
                        Map.of()));
        List<CatalogSearchHit> hits = withAttributes(query.tenantId(), rows);
        Map<String, Map<String, Long>> facets = facets(predicate, params);
        return new CatalogSearchResult(hits, totalElements, facets);
    }

    @Override
    public long countEligible(UUID tenantId, Set<UUID> eligibleManufacturerIds) {
        if (eligibleManufacturerIds == null || eligibleManufacturerIds.isEmpty()) {
            return 0;
        }
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("tenantId", tenantId)
                .addValue("manufacturers", eligibleManufacturerIds);
        Long count = jdbc.queryForObject(
                "select count(*) from sku s join product p on p.tenant_id = s.tenant_id and p.id = s.product_id"
                        + " where s.tenant_id = :tenantId and s.status = 'ACTIVE' and p.status = 'PUBLISHED'"
                        + " and p.manufacturer_id in (:manufacturers)",
                params, Long.class);
        return count == null ? 0 : count;
    }

    /** Predicado completo (base + filtros opcionales) y parametros nombrados que consume. */
    private static String predicate(CatalogSearchQuery query, MapSqlParameterSource params) {
        StringBuilder where = new StringBuilder(BASE_PREDICATE);
        if (query.manufacturerId() != null) {
            where.append(" and p.manufacturer_id = :manufacturerId");
            params.addValue("manufacturerId", query.manufacturerId());
        }
        if (query.skuId() != null) {
            where.append(" and s.id = :skuId");
            params.addValue("skuId", query.skuId());
        }
        if (query.categoryPath() != null && !query.categoryPath().isBlank()) {
            where.append(" and (c.path = :categoryPath or c.path like :categoryPathLike)");
            params.addValue("categoryPath", query.categoryPath());
            params.addValue("categoryPathLike", query.categoryPath() + "/%");
        }
        int tokenIndex = 0;
        for (String token : query.tokens()) {
            String name = "q" + tokenIndex++;
            where.append(" and p.search_text like :").append(name);
            params.addValue(name, "%" + token + "%");
        }
        int attrIndex = 0;
        for (Map.Entry<String, String> attribute : query.attributes().entrySet()) {
            String codeName = "attrCode" + attrIndex;
            String valueName = "attrValue" + attrIndex;
            attrIndex++;
            where.append(" and exists (select 1 from sku_attribute_value v")
                    .append(" join product_attribute a on a.tenant_id = v.tenant_id and a.id = v.attribute_id")
                    .append(" where v.tenant_id = s.tenant_id and v.sku_id = s.id")
                    .append(" and a.code = :").append(codeName)
                    .append(" and v.normalized_value = :").append(valueName).append(")");
            params.addValue(codeName, attribute.getKey());
            params.addValue(valueName, attribute.getValue());
        }
        return where.toString();
    }

    /** Atributos normalizados (codigo -> valor) de los SKU de la pagina, en una sola consulta. */
    private List<CatalogSearchHit> withAttributes(UUID tenantId, List<CatalogSearchHit> rows) {
        if (rows.isEmpty()) {
            return rows;
        }
        List<UUID> skuIds = rows.stream().map(CatalogSearchHit::skuId).toList();
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("tenantId", tenantId)
                .addValue("skuIds", skuIds);
        Map<UUID, Map<String, String>> values = new LinkedHashMap<>();
        jdbc.query("""
                select v.sku_id, a.code, v.normalized_value
                from sku_attribute_value v
                join product_attribute a on a.tenant_id = v.tenant_id and a.id = v.attribute_id
                where v.tenant_id = :tenantId and v.sku_id in (:skuIds)
                order by a.code asc
                """, params, rs -> {
            UUID skuId = rs.getObject(1, UUID.class);
            values.computeIfAbsent(skuId, key -> new LinkedHashMap<>()).put(rs.getString(2), rs.getString(3));
        });
        List<CatalogSearchHit> enriched = new ArrayList<>(rows.size());
        for (CatalogSearchHit row : rows) {
            Map<String, String> attributes = values.getOrDefault(row.skuId(), Map.of());
            enriched.add(new CatalogSearchHit(row.skuId(), row.skuCode(), row.skuName(), row.uom(),
                    row.licenseType(), row.termMonths(), row.productId(), row.productName(), row.productType(),
                    row.catalogId(), row.manufacturerId(), row.categoryId(), row.categoryName(),
                    attributes));
        }
        return enriched;
    }

    /** Facetas por atributo filtrable sobre el conjunto filtrado y elegible. */
    private Map<String, Map<String, Long>> facets(String predicate, MapSqlParameterSource params) {
        Map<String, Map<String, Long>> facets = new LinkedHashMap<>();
        jdbc.query("select a.code, v.normalized_value, count(*) as n " + FROM_CLAUSE
                        + " join sku_attribute_value v on v.tenant_id = s.tenant_id and v.sku_id = s.id"
                        + " join product_attribute a on a.tenant_id = v.tenant_id and a.id = v.attribute_id"
                        + " where " + predicate + " and a.filterable = true"
                        + " group by a.code, v.normalized_value"
                        + " order by a.code asc, n desc, v.normalized_value asc",
                params, rs -> {
                    String code = rs.getString(1);
                    String value = rs.getString(2);
                    long count = rs.getLong(3);
                    facets.computeIfAbsent(code, key -> new LinkedHashMap<>()).put(value, count);
                });
        return facets;
    }
}
