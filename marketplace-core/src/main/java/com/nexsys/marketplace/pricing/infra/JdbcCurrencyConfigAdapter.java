package com.nexsys.marketplace.pricing.infra;

import com.nexsys.marketplace.pricing.domain.CurrencyConfigPort;
import com.nexsys.marketplace.pricing.domain.CurrencyConfigRow;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Date;
import java.util.List;

/** Adaptador JDBC de {@code currency_config} (WF-18, tabla global de plataforma). */
@Repository
public class JdbcCurrencyConfigAdapter implements CurrencyConfigPort {

    private final JdbcTemplate jdbc;

    public JdbcCurrencyConfigAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<CurrencyConfigRow> findByCurrency(String currency) {
        return jdbc.query("""
                select currency, minor_units, valid_from, valid_to
                from currency_config
                where currency = ?
                order by valid_from desc
                """, (rs, rowNum) -> new CurrencyConfigRow(
                rs.getString(1),
                rs.getInt(2),
                rs.getDate(3).toLocalDate(),
                rs.getDate(4) == null ? null : rs.getDate(4).toLocalDate()), currency);
    }
}
