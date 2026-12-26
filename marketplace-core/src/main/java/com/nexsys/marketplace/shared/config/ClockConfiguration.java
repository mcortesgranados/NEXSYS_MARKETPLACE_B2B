package com.nexsys.marketplace.shared.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/** Reloj unico de la aplicacion (WF-05): las reglas con fecha (vigencia de autorizaciones, contratos) lo usan. */
@Configuration
public class ClockConfiguration {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
