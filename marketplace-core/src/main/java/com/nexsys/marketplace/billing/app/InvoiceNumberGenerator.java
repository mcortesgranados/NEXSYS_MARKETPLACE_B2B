package com.nexsys.marketplace.billing.app;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.util.UUID;

/** Numero de factura por tenant y ano: {@code INV-2026-000123}. */
@Component
public class InvoiceNumberGenerator {

    private final JdbcTemplate jdbc;
    private final Clock clock;

    public InvoiceNumberGenerator(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    public String next(UUID tenantId) {
        int year = LocalDate.now(clock).getYear();
        Long value = jdbc.queryForObject("""
                INSERT INTO invoice_sequence (tenant_id, year, next_value)
                VALUES (?, ?, 1)
                ON CONFLICT (tenant_id, year)
                DO UPDATE SET next_value = invoice_sequence.next_value + 1
                RETURNING next_value
                """, Long.class, tenantId, year);
        if (value == null) {
            throw new IllegalStateException("No se pudo generar el numero de factura");
        }
        return "INV-%d-%06d".formatted(year, value);
    }
}
