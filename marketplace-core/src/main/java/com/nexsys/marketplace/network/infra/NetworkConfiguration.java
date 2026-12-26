package com.nexsys.marketplace.network.infra;

import com.nexsys.marketplace.network.domain.AuthorizationPolicy;
import com.nexsys.marketplace.network.domain.CertificationRepository;
import com.nexsys.marketplace.network.domain.ContractEvaluator;
import com.nexsys.marketplace.network.domain.ContractRepository;
import com.nexsys.marketplace.network.domain.ContractRuleRepository;
import com.nexsys.marketplace.network.domain.ManufacturerAuthorizationRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * Cableado del dominio de red comercial: {@link AuthorizationPolicy} (WF-05) y {@link ContractEvaluator}
 * (WF-08) son clases de dominio sin estereotipos de Spring (DomainPurityTest); se registran como beans
 * aqui con el {@link Clock} de la app.
 */
@Configuration
public class NetworkConfiguration {

    @Bean
    public AuthorizationPolicy authorizationPolicy(ManufacturerAuthorizationRepository authorizations,
                                                   CertificationRepository certifications, Clock clock) {
        return new AuthorizationPolicy(authorizations, certifications, clock);
    }

    @Bean
    public ContractEvaluator contractEvaluator(ContractRepository contracts, ContractRuleRepository rules) {
        return new ContractEvaluator(contracts, rules);
    }
}
