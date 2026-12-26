package com.nexsys.marketplace.network.infra;

import com.nexsys.marketplace.network.domain.AuthorizationPolicy;
import com.nexsys.marketplace.network.domain.CertificationRepository;
import com.nexsys.marketplace.network.domain.ManufacturerAuthorizationRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * Cableado del dominio de red comercial (WF-05): {@link AuthorizationPolicy} es una clase de dominio sin
 * estereotipos de Spring (DomainPurityTest); se registra como bean aqui con el {@link Clock} de la app.
 */
@Configuration
public class NetworkConfiguration {

    @Bean
    public AuthorizationPolicy authorizationPolicy(ManufacturerAuthorizationRepository authorizations,
                                                   CertificationRepository certifications, Clock clock) {
        return new AuthorizationPolicy(authorizations, certifications, clock);
    }
}
