package com.nexsys.marketplace.pricing.infra;

import com.nexsys.marketplace.pricing.domain.FxRatePort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;

/** Adaptador JDBC de {@code fx_rate} (WF-18): tasa registrada mas reciente con fecha <= la pedida. */
@Repository
public class JdbcFxRateAdapter implements FxRatePort {

    private final JdbcTemplate jdbc;

    public JdbcFxRateAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<BigDecimal> findRate(String base, String quote, LocalDate onDate) {
        return jdbc.query("""
                select rate
                from fx_rate
                where base = ? and quote = ? and rate_date <= ?
                order by rate_date desc, source asc
                limit 1
                """, (rs, rowNum) -> rs.getBigDecimal(1), base, quote, java.sql.Date.valueOf(onDate))
                .stream().findFirst();
    }
}
