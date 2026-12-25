package com.nexsys.marketplace.architecture;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexsys.marketplace.catalog.fixtures.api.ApiTouchesInfra;
import com.nexsys.marketplace.catalog.fixtures.app.AppTouchesApi;
import com.nexsys.marketplace.catalog.fixtures.app.AppTouchesForeignInfra;
import com.nexsys.marketplace.catalog.fixtures.domain.DomainUsesJackson;
import com.nexsys.marketplace.catalog.infra.ProductJpaRepository;
import com.nexsys.marketplace.pricing.infra.PriceListJpaRepository;
import com.nexsys.marketplace.tenancy.api.TenantController;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Prueba negativa de las reglas: una dependencia cruzada introducida a proposito debe hacer fallar
 * la regla. Es la evidencia de que ArchUnit no es decorativo.
 */
class ArchitectureRulesTest {

    private static final ClassFileImporter IMPORTER = new ClassFileImporter();

    @Test
    void api_sobre_infra_viola_capas() {
        JavaClasses classes = IMPORTER.importClasses(ApiTouchesInfra.class, ProductJpaRepository.class);

        assertThat(LayerArchitectureTest.API_NO_DEPENDE_DE_INFRA.evaluate(classes).hasViolation()).isTrue();
    }

    @Test
    void dominio_sobre_jackson_viola_pureza() {
        JavaClasses classes = IMPORTER.importClasses(DomainUsesJackson.class, ObjectMapper.class);

        assertThat(DomainPurityTest.DOMINIO_SIN_SPRING_WEB_JACKSON_NI_ESTEREOTIPOS.evaluate(classes).hasViolation()).isTrue();
    }

    @Test
    void app_sobre_api_viola_capas() {
        JavaClasses classes = IMPORTER.importClasses(AppTouchesApi.class, TenantController.class);

        assertThat(LayerArchitectureTest.APP_NO_DEPENDE_DE_API_NI_INFRA.evaluate(classes).hasViolation()).isTrue();
    }

    @Test
    void app_de_un_contexto_sobre_infra_de_otro_viola_capas_y_frontera() {
        JavaClasses classes = IMPORTER.importClasses(AppTouchesForeignInfra.class, PriceListJpaRepository.class);

        assertThat(LayerArchitectureTest.APP_NO_DEPENDE_DE_API_NI_INFRA.evaluate(classes).hasViolation()).isTrue();
        assertThat(ContextBoundaryTest.CONTEXTOS_SOLO_POR_API.evaluate(classes).hasViolation()).isTrue();
    }
}
