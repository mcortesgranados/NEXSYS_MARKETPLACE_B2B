package com.nexsys.marketplace.shared.tenant;

import jakarta.persistence.EntityManagerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Sustituye el gestor de transacciones por defecto por uno que propaga el tenant a PostgreSQL.
 * {@code nexsys.tenancy.bind-tenant=false} solo se usa en las pruebas H2, donde {@code set_config} no existe.
 */
@Configuration
public class TenancyConfiguration {

    @Bean
    public PlatformTransactionManager transactionManager(
            EntityManagerFactory entityManagerFactory,
            @Value("${nexsys.tenancy.bind-tenant:true}") boolean bindTenant) {
        return new TenantAwareJpaTransactionManager(entityManagerFactory, bindTenant);
    }
}
