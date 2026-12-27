package com.nexsys.marketplace.pricing.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;

/** Puerto de lectura de {@code fx_rate} (WF-18): tasa registrada mas reciente con fecha <= {@code onDate}. */
public interface FxRatePort {

    Optional<BigDecimal> findRate(String base, String quote, LocalDate onDate);
}
