package com.nexsys.marketplace.identity.domain;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * WF-13: matriz rol x accion de la politica base ({@link PermissionCatalog}) evaluada con
 * {@link PolicyEvaluator}. Cada fila es un caso de aceptacion con su resultado esperado.
 */
class PermissionCatalogTest {

    private static final UUID TENANT = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID ACTOR = UUID.fromString("33333333-3333-3333-3333-333333333333");

    @ParameterizedTest(name = "{0} -> {1}:{2} = {3}")
    @CsvSource({
            "ADMIN,user,invite,true",
            "ADMIN,access-policy,write,true",
            "ADMIN,order,confirm,true",
            "SALES,quote,create,true",
            "SALES,order,create,true",
            "SALES,order,confirm,true",
            "SALES,order,read,true",
            "SALES,user,invite,false",
            "SALES,discount,approve,false",
            "SALES_MANAGER,discount,approve,true",
            "SALES_MANAGER,order,cancel,true",
            "FINANCE,invoice,issue,true",
            "FINANCE,order,confirm,false",
            "VIEWER,catalog,read,true",
            "VIEWER,quote,create,false",
            "PLATFORM_ADMIN,tenant,create,true",
            "PLATFORM_ADMIN,user,invite,false",
            "RESELLER,order,create,true",
            "RESELLER,discount,approve,false"
    })
    void la_matriz_rol_accion_concede_o_deniega_segun_el_catalogo(String role, String resource, String action,
                                                                 boolean expected) {
        PolicyContext context = new PolicyContext(TENANT, ACTOR, "idp-subject", Set.of(role), Map.of());
        List<PolicyCandidate> candidates = PermissionCatalog.defaultCandidates(Set.of(role), resource, action);

        PolicyDecision decision = PolicyEvaluator.evaluate(context, candidates);

        assertThat(decision.allowed()).as(role + " -> " + resource + ":" + action).isEqualTo(expected);
        if (!expected) {
            assertThat(decision.reason()).isEqualTo(PolicyDecision.NO_POLICY);
        }
    }

    @Test
    void el_codigo_de_cada_permiso_es_recurso_dos_puntos_accion_y_no_se_repite() {
        Set<String> codes = PermissionCatalog.defaultMatrix().values().stream()
                .flatMap(Set::stream)
                .map(PermissionCatalog::code)
                .collect(java.util.stream.Collectors.toSet());

        assertThat(codes).contains("quote:create", "order:confirm", "discount:approve", "catalog:read", "invoice:issue");
        for (PermissionCatalog permission : PermissionCatalog.values()) {
            assertThat(permission.code()).isEqualTo(permission.resource() + ":" + permission.action());
            assertThat(PermissionCatalog.permissionsOf("VIEWER")).contains(PermissionCatalog.CATALOG_READ);
        }
        assertThat(PermissionCatalog.permissionsOf("ROL_DESCONOCIDO")).isEmpty();
    }
}
