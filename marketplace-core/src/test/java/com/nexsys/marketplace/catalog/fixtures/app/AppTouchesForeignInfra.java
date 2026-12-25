package com.nexsys.marketplace.catalog.fixtures.app;

import com.nexsys.marketplace.pricing.infra.PriceListJpaRepository;

/** FIXTURE DE PRUEBA NEGATIVA: una supuesta clase app de catalog que toca pricing.infra. */
public class AppTouchesForeignInfra {

    public Class<?> repositorioAjeno() {
        return PriceListJpaRepository.class;
    }
}
