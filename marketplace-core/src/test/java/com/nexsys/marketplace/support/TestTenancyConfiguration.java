package com.nexsys.marketplace.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;

/**
 * Registra {@link TestTenantFilter} solo en las pruebas que la importan, entre el filtro de
 * correlacion (HIGHEST_PRECEDENCE) y el de idempotencia (+20). No se escanea en produccion ni en el
 * resto de pruebas.
 */
@TestConfiguration
public class TestTenancyConfiguration {

    @Bean
    public FilterRegistrationBean<TestTenantFilter> testTenantFilter() {
        FilterRegistrationBean<TestTenantFilter> registration = new FilterRegistrationBean<>(new TestTenantFilter());
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
        registration.addUrlPatterns("/*");
        return registration;
    }
}
