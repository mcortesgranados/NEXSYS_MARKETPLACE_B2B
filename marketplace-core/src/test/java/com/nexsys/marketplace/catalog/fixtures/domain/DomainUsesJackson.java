package com.nexsys.marketplace.catalog.fixtures.domain;

import com.fasterxml.jackson.databind.ObjectMapper;

/** FIXTURE DE PRUEBA NEGATIVA: un supuesto dominio que usa Jackson. ArchUnit debe rechazarlo. */
public class DomainUsesJackson {

    private final ObjectMapper mapper = new ObjectMapper();

    public ObjectMapper mapper() {
        return mapper;
    }
}
