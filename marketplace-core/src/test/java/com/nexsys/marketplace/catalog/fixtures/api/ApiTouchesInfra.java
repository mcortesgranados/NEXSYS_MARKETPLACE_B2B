package com.nexsys.marketplace.catalog.fixtures.api;

import com.nexsys.marketplace.catalog.infra.ProductJpaRepository;

/** FIXTURE DE PRUEBA NEGATIVA: una supuesta clase api que toca infra. ArchUnit debe rechazarla. */
public class ApiTouchesInfra {

    public Class<?> repositorio() {
        return ProductJpaRepository.class;
    }
}
