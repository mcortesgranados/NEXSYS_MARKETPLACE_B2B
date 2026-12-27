package com.nexsys.marketplace.pricing.infra;

import com.nexsys.marketplace.pricing.domain.TaxRatePort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;

/** Adaptador JDBC de {@code tax_rate} (WF-18): tasa vigente en {@code [valid_from, valid_to]}. */
@Repository
public class JdbcTaxRateAdapter implements TaxRatePort {

    private final JdbcTemplate jdbc;

    public JdbcTaxRateAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<BigDecimal> findRate(String country, String taxCategory, LocalDate onDate) {
        return jdbc.query("""
                select rate
                from tax_rate
                where country = ? and tax_category = ? and valid_from <= ?
                  and (valid_to is null or valid_to >= ?)
                order by valid_from desc
                limit 1
                """, (rs, rowNum) -> rs.getBigDecimal(1), country, taxCategory,
                        java.sql.Date.valueOf(onDate), java.sql.Date.valueOf(onDate))
                .stream().findFirst();
    }
}
