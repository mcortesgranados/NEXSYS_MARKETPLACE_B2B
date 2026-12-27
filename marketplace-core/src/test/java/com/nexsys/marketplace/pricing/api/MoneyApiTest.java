package com.nexsys.marketplace.pricing.api;

import com.nexsys.marketplace.support.AbstractH2Test;
import com.nexsys.marketplace.support.TestAuth;
import com.nexsys.marketplace.support.TestAuthConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * WF-18 sobre H2: contrato HTTP de {@code /api/v1/pricing/convert}, {@code /tax} y {@code /currencies}
 * (tablas globales creadas en la prueba con el mismo DDL de {@code V11}); sin token 401 y sin tasa
 * vigente {@code 422 FX_RATE_UNAVAILABLE}/{@code TAX_RATE_UNAVAILABLE}.
 */
@AutoConfigureMockMvc
@Import(TestAuthConfiguration.class)
class MoneyApiTest extends AbstractH2Test {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TestAuth testAuth;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void tablasGlobales() {
        jdbc.execute("create table if not exists currency_config (currency varchar(3) not null, minor_units integer not null, valid_from date not null, valid_to date, primary key (currency, valid_from))");
        jdbc.execute("create table if not exists fx_rate (id uuid primary key, base varchar(3) not null, quote varchar(3) not null, rate numeric(19, 6) not null, rate_date date not null, source varchar(80) not null, created_at timestamp default now())");
        jdbc.execute("create table if not exists tax_rate (id uuid primary key, country varchar(2) not null, tax_category varchar(32) not null, rate numeric(9, 4) not null, valid_from date not null, valid_to date)");
        jdbc.update("delete from currency_config");
        jdbc.update("delete from fx_rate");
        jdbc.update("delete from tax_rate");
        jdbc.update("insert into currency_config (currency, minor_units, valid_from, valid_to) values ('COP', 2, DATE '2020-01-01', null)");
        jdbc.update("insert into currency_config (currency, minor_units, valid_from, valid_to) values ('JPY', 0, DATE '2020-01-01', null)");
        jdbc.update("insert into fx_rate (id, base, quote, rate, rate_date, source) values (?, 'USD', 'COP', 4000.000000, DATE '2026-01-01', 'TEST')", UUID.randomUUID());
        jdbc.update("insert into tax_rate (id, country, tax_category, rate, valid_from, valid_to) values (?, 'CO', 'STANDARD', 19.0000, DATE '2020-01-01', null)", UUID.randomUUID());
    }

    @Test
    void convierte_calcula_impuesto_y_expone_unidades_menores() throws Exception {
        TestAuth.Actor viewer = testAuth.actorFor(UUID.randomUUID(), "VIEWER");

        mockMvc.perform(post("/api/v1/pricing/convert").header("Authorization", viewer.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":\"100.00\",\"baseCurrency\":\"USD\",\"quoteCurrency\":\"COP\",\"onDate\":\"2026-06-15\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rate").value("4000.000000"))
                .andExpect(jsonPath("$.convertedAmount").value("400000.00"))
                .andExpect(jsonPath("$.minorUnits").value(2));
        mockMvc.perform(post("/api/v1/pricing/convert").header("Authorization", viewer.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":\"100.00\",\"baseCurrency\":\"USD\",\"quoteCurrency\":\"COP\",\"onDate\":\"2025-12-31\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("FX_RATE_UNAVAILABLE"));

        mockMvc.perform(post("/api/v1/pricing/tax").header("Authorization", viewer.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":\"1000.00\",\"currency\":\"COP\",\"country\":\"CO\",\"taxCategory\":\"STANDARD\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ratePercent").value("19.0000"))
                .andExpect(jsonPath("$.taxAmount").value("190.00"))
                .andExpect(jsonPath("$.totalAmount").value("1190.00"))
                .andExpect(jsonPath("$.exempt").value(false));
        mockMvc.perform(post("/api/v1/pricing/tax").header("Authorization", viewer.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":\"1000.00\",\"currency\":\"COP\",\"country\":\"CO\",\"taxCategory\":\"EXEMPT\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.taxAmount").value("0.00"))
                .andExpect(jsonPath("$.exempt").value(true));
        mockMvc.perform(post("/api/v1/pricing/tax").header("Authorization", viewer.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":\"1000.00\",\"currency\":\"COP\",\"country\":\"CO\",\"taxCategory\":\"LUJO\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("TAX_RATE_UNAVAILABLE"));

        mockMvc.perform(get("/api/v1/pricing/currencies/JPY").header("Authorization", viewer.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.minorUnits").value(0));
        mockMvc.perform(post("/api/v1/pricing/convert").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":\"1\",\"baseCurrency\":\"USD\",\"quoteCurrency\":\"COP\"}"))
                .andExpect(status().isUnauthorized());
    }
}
