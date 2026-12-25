package com.nexsys.marketplace.shared.api;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Metadatos del contrato OpenAPI que se sirve en {@code /v3/api-docs} y se exporta a
 * {@code docs/api/openapi.json} en cada build (WF-02).
 */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI marketplaceOpenApi() {
        return new OpenAPI().info(new Info()
                .title("Nexsys Marketplace B2B — Core API")
                .version("v1")
                .description("""
                        Contrato HTTP del nucleo transaccional del marketplace B2B.
                        Los errores siguen RFC 9457 (application/problem+json) con un codigo estable del
                        catalogo ErrorCode, correlationId y, cuando aplica, errors[], retryAfter y tenantId."""));
    }
}
