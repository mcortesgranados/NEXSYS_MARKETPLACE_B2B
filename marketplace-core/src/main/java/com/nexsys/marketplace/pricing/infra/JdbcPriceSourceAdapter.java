package com.nexsys.marketplace.pricing.infra;

import com.nexsys.marketplace.pricing.domain.PriceBasis;
import com.nexsys.marketplace.pricing.domain.PriceSource;
import com.nexsys.marketplace.pricing.domain.PriceContext;
import com.nexsys.marketplace.pricing.domain.PriceSourcePort;
import com.nexsys.marketplace.pricing.domain.PricedSku;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

/**
 * Adaptador JDBC de {@link PriceSourcePort} (WF-15). Corre dentro de la transaccion de solo lectura del
 * calculo, con {@code app.tenant_id} fijado, asi que la RLS limita las filas al tenant. La resolucion de
 * lista sigue 05 §4.2 paso 1: lista de contrato vigente del partner y fabricante (escalon 1) -> lista por
 * tier del partner (2) -> lista publica (3); dentro de la lista gana el item con mayor cantidad minima y
 * termino coincidente, luego mayor prioridad y menor precio.
 */
@Repository
public class JdbcPriceSourceAdapter implements PriceSourcePort {

    private static final String SKU_SQL = """
            select s.id, s.sku_code, s.license_type, s.term_months
            from sku s
            join product p on p.tenant_id = s.tenant_id and p.id = s.product_id
            where s.tenant_id = ? and s.id = ? and s.status = 'ACTIVE' and p.status = 'PUBLISHED'
            """;

    private static final String PARTNER_TIER_SQL = "select tier from partner where tenant_id = ? and id = ?";

    private static final String CONTEXT_SQL = """
            select p.id, p.category_id, p.manufacturer_id
            from sku s
            join product p on p.tenant_id = s.tenant_id and p.id = s.product_id
            where s.tenant_id = ? and s.id = ? and s.status = 'ACTIVE' and p.status = 'PUBLISHED'
            """;

    private static final String SOURCE_SQL = """
            with sku_info as (
                select p.manufacturer_id
                from sku s
                join product p on p.tenant_id = s.tenant_id and p.id = s.product_id
                where s.tenant_id = :tenant and s.id = :sku
            ),
            candidates as (
                select pl.id as list_id, pl.name as list_name, pl.revision as list_version, pl.currency,
                       pl.valid_to,
                       case
                         when pl.contract_id is not null and exists (
                             select 1 from contract c
                              where c.tenant_id = pl.tenant_id and c.id = pl.contract_id
                                and c.partner_id = :partner and c.status = 'ACTIVE'
                                and c.valid_from <= :asOf
                                and (c.valid_to is null or c.valid_to >= :asOf)
                                and c.manufacturer_id = si.manufacturer_id)
                           then 1
                         when pl.partner_tier is not null and pl.partner_tier = :tier then 2
                         when pl.is_public = true then 3
                       end as list_rank
                from price_list pl
                cross join sku_info si
                where pl.tenant_id = :tenant and pl.manufacturer_id = si.manufacturer_id
                  and pl.status = 'ACTIVE'
                  and pl.valid_from <= :asOf
                  and (pl.valid_to is null or pl.valid_to >= :asOf)
            )
            select c.list_id, c.list_name, c.list_version, c.currency, c.valid_to, i.id as item_id,
                   i.list_price, i.price_basis, i.minimum_quantity, i.term_months
            from candidates c
            join price_list_item i on i.tenant_id = :tenant and i.price_list_id = c.list_id and i.sku_id = :sku
            where c.list_rank is not null
              and i.minimum_quantity <= :quantity
              and (i.term_months is null or i.term_months = :termMonths)
            order by c.list_rank asc, i.minimum_quantity desc,
                     case when i.term_months is null then 1 else 0 end asc,
                     i.priority desc, i.list_price asc, c.list_id asc
            limit 1
            """;

    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate named;

    public JdbcPriceSourceAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        this.named = new NamedParameterJdbcTemplate(jdbc);
    }

    @Override
    public Optional<PricedSku> findPricedSku(UUID tenantId, UUID skuId) {
        return jdbc.query(SKU_SQL, (rs, rowNum) -> new PricedSku(
                rs.getObject(1, UUID.class),
                rs.getString(2),
                rs.getString(3),
                rs.getObject(4, Integer.class)), tenantId, skuId).stream().findFirst();
    }

    @Override
    public boolean partnerExists(UUID tenantId, UUID partnerId) {
        Integer count = jdbc.queryForObject(
                "select count(*) from partner where tenant_id = ? and id = ?", Integer.class, tenantId, partnerId);
        return count != null && count > 0;
    }

    @Override
    public Optional<PriceContext> findPriceContext(UUID tenantId, UUID skuId, int quantity) {
        return jdbc.query(CONTEXT_SQL, (rs, rowNum) -> new PriceContext(skuId, rs.getObject(1, UUID.class),
                rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), quantity), tenantId, skuId)
                .stream().findFirst();
    }

    @Override
    public Optional<PriceSource> resolvePriceSource(UUID tenantId, UUID partnerId, UUID skuId, int quantity,
                                                    Integer termMonths, LocalDate asOf) {
        Optional<String> tier = jdbc.query(PARTNER_TIER_SQL, (rs, rowNum) -> rs.getString(1), tenantId, partnerId)
                .stream().findFirst();
        if (tier.isEmpty()) {
            return Optional.empty();
        }
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("tenant", tenantId)
                .addValue("partner", partnerId)
                .addValue("sku", skuId)
                .addValue("tier", tier.get())
                .addValue("asOf", asOf)
                .addValue("quantity", quantity)
                .addValue("termMonths", termMonths);
        return named.query(SOURCE_SQL, params, (rs, rowNum) -> mapSource(rs)).stream().findFirst();
    }

    private static PriceSource mapSource(ResultSet rs) throws SQLException {
        Date validTo = rs.getDate(5);
        return new PriceSource(
                rs.getObject(1, UUID.class),
                rs.getString(2),
                rs.getLong(3),
                rs.getString(4),
                validTo == null ? null : validTo.toLocalDate(),
                rs.getObject(6, UUID.class),
                rs.getBigDecimal(7),
                PriceBasis.valueOf(rs.getString(8)),
                rs.getInt(9),
                rs.getObject(10, Integer.class));
    }
}
