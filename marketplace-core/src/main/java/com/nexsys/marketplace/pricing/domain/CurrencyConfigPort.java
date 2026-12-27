package com.nexsys.marketplace.pricing.domain;

import java.util.List;

/** Puerto de lectura de {@code currency_config}; el adaptador JDBC vive en {@code pricing.infra}. */
public interface CurrencyConfigPort {

    List<CurrencyConfigRow> findByCurrency(String currency);
}
