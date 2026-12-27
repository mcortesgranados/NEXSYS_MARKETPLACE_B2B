package com.nexsys.marketplace.pricing.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;

/** Puerto de lectura de {@code tax_rate} (WF-18): tasa vigente por pais y categoria en una fecha. */
public interface TaxRatePort {

    Optional<BigDecimal> findRate(String country, String taxCategory, LocalDate onDate);
}
