package com.nexsys.marketplace.support;

import com.nexsys.marketplace.identity.app.IdentityService;
import com.nexsys.marketplace.identity.security.LocalTokenIssuer;
import com.nexsys.marketplace.tenancy.app.TenantService;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/** Expone {@link TestAuth} solo en las pruebas HTTP que la importan (WF-12). */
@TestConfiguration
public class TestAuthConfiguration {

    @Bean
    public TestAuth testAuth(IdentityService identityService, TenantService tenantService, LocalTokenIssuer issuer) {
        return new TestAuth(identityService, tenantService, issuer);
    }
}
