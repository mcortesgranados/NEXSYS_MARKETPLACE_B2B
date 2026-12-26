package com.nexsys.marketplace.catalog.infra;

import com.nexsys.marketplace.catalog.domain.PartnerAuthorizationSnapshot;
import com.nexsys.marketplace.catalog.domain.PartnerContractSnapshot;
import com.nexsys.marketplace.catalog.domain.PartnerEligibilityPort;
import com.nexsys.marketplace.catalog.domain.PartnerSnapshot;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Adaptador JDBC de {@link PartnerEligibilityPort} (WF-11): lee {@code partner},
 * {@code manufacturer_authorization} y {@code contract} del tenant por SQL, sin depender de las clases de
 * {@code network} (PKG-02). Corre dentro de la transaccion de solo lectura de {@code CatalogQueryService},
 * que ya fijo {@code app.tenant_id}, asi que la RLS limita las filas al tenant en contexto. Los
 * predicados de vigencia y cobertura son de dominio ({@code PartnerEligibilitySpec}); aqui solo se leen
 * filas.
 */
@Repository
public class JdbcPartnerEligibilityAdapter implements PartnerEligibilityPort {

    private static final String PARTNER_SQL = """
            select id, status, territory, segment
            from partner
            where tenant_id = ? and id = ?
            """;

    private static final String AUTHORIZATIONS_SQL = """
            select manufacturer_id, status, territory, segment, valid_from, valid_to
            from manufacturer_authorization
            where tenant_id = ? and partner_id = ?
            order by manufacturer_id, valid_from
            """;

    private static final String CONTRACTS_SQL = """
            select manufacturer_id, status, valid_from, valid_to
            from contract
            where tenant_id = ? and partner_id = ?
            order by manufacturer_id, valid_from
            """;

    private static final RowMapper<PartnerSnapshot> PARTNER_MAPPER = (rs, rowNum) -> new PartnerSnapshot(
            rs.getObject(1, UUID.class),
            rs.getString(2),
            rs.getString(3),
            rs.getString(4));

    private static final RowMapper<PartnerAuthorizationSnapshot> AUTHORIZATION_MAPPER = (rs, rowNum) ->
            new PartnerAuthorizationSnapshot(
                    rs.getObject(1, UUID.class),
                    rs.getString(2),
                    rs.getString(3),
                    rs.getString(4),
                    date(rs, 5),
                    date(rs, 6));

    private static final RowMapper<PartnerContractSnapshot> CONTRACT_MAPPER = (rs, rowNum) ->
            new PartnerContractSnapshot(
                    rs.getObject(1, UUID.class),
                    rs.getString(2),
                    date(rs, 3),
                    date(rs, 4));

    private final JdbcTemplate jdbc;

    public JdbcPartnerEligibilityAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<PartnerSnapshot> findPartner(UUID tenantId, UUID partnerId) {
        return jdbc.query(PARTNER_SQL, PARTNER_MAPPER, tenantId, partnerId).stream().findFirst();
    }

    @Override
    public List<PartnerAuthorizationSnapshot> findAuthorizations(UUID tenantId, UUID partnerId) {
        return jdbc.query(AUTHORIZATIONS_SQL, AUTHORIZATION_MAPPER, tenantId, partnerId);
    }

    @Override
    public List<PartnerContractSnapshot> findContracts(UUID tenantId, UUID partnerId) {
        return jdbc.query(CONTRACTS_SQL, CONTRACT_MAPPER, tenantId, partnerId);
    }

    private static LocalDate date(ResultSet rs, int column) throws SQLException {
        Date value = rs.getDate(column);
        return value == null ? null : value.toLocalDate();
    }
}
