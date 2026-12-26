package com.nexsys.marketplace.catalog.infra;

import com.nexsys.marketplace.catalog.domain.ManufacturerQueryPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.UUID;

/**
 * Adaptador JDBC de {@link ManufacturerQueryPort} (WF-10): {@code manufacturer} es una tabla de referencia
 * global sin RLS, asi que la consulta no depende del tenant en contexto.
 */
@Repository
public class JdbcManufacturerQueryAdapter implements ManufacturerQueryPort {

    private final JdbcTemplate jdbc;

    public JdbcManufacturerQueryAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean existsActive(UUID manufacturerId) {
        Boolean exists = jdbc.queryForObject(
                "select exists(select 1 from manufacturer where id = ? and status = 'ACTIVE')",
                Boolean.class, manufacturerId);
        return Boolean.TRUE.equals(exists);
    }
}
