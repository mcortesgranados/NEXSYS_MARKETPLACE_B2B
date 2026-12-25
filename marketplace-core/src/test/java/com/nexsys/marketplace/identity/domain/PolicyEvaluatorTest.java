package com.nexsys.marketplace.identity.domain;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * WF-13: reglas del evaluador ABAC. DENY gana siempre, una ALLOW que aplique permite, y sin politica
 * que permita se deniega (por defecto: denegar). Cada condicion declarativa se prueba con su caso
 * verdadero y su caso falso.
 */
class PolicyEvaluatorTest {

    private static final UUID TENANT = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID OTHER_TENANT = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID ACTOR = UUID.fromString("33333333-3333-3333-3333-333333333333");

    private static PolicyContext context(String... roles) {
        return new PolicyContext(TENANT, ACTOR, "idp-subject", Set.of(roles),
                Map.of("actor.id", ACTOR.toString(), "actor.partnerId", "P-A", "actor.territory", "CO",
                        "resource.partnerId", "P-B", "resource.territory", "co", "resource.tenantId", TENANT.toString()));
    }

    @Test
    void sin_politica_que_permita_se_deniega_por_defecto() {
        PolicyDecision decision = PolicyEvaluator.evaluate(context("SALES"), List.of());

        assertThat(decision.allowed()).isFalse();
        assertThat(decision.reason()).isEqualTo(PolicyDecision.NO_POLICY);
        assertThat(decision.policyId()).isNull();
    }

    @Test
    void un_sujeto_sin_roles_no_pasa_aunque_haya_politicas() {
        PolicyContext sinRoles = new PolicyContext(TENANT, ACTOR, "idp-subject", Set.of(), Map.of());
        List<PolicyCandidate> candidates = List.of(new PolicyCandidate("p1", "*", PolicyEffect.ALLOW, null, 10));

        PolicyDecision decision = PolicyEvaluator.evaluate(sinRoles, candidates);

        assertThat(decision.allowed()).isFalse();
        assertThat(decision.reason()).isEqualTo(PolicyDecision.NO_ROLES);
    }

    @Test
    void una_politica_deny_prevalece_sobre_la_matriz_base() {
        List<PolicyCandidate> candidates = List.of(
                PolicyCandidate.catalog("SALES", "quote", "create"),
                new PolicyCandidate("p-deny", "role:SALES", PolicyEffect.DENY, null, 0));

        PolicyDecision decision = PolicyEvaluator.evaluate(context("SALES"), candidates);

        assertThat(decision.allowed()).isFalse();
        assertThat(decision.reason()).isEqualTo(PolicyDecision.EXPLICIT_DENY);
        assertThat(decision.policyId()).isEqualTo("p-deny");
    }

    @Test
    void entre_varias_allow_gana_la_de_mayor_prioridad() {
        List<PolicyCandidate> candidates = List.of(
                new PolicyCandidate("p-baja", "role:SALES", PolicyEffect.ALLOW, null, 10),
                new PolicyCandidate("p-alta", "user:" + ACTOR, PolicyEffect.ALLOW, null, 500));

        PolicyDecision decision = PolicyEvaluator.evaluate(context("SALES"), candidates);

        assertThat(decision.allowed()).isTrue();
        assertThat(decision.policyId()).isEqualTo("p-alta");
    }

    @Test
    void el_comodin_y_los_sujetos_por_usuario_o_por_subject_se_aplican_solo_a_quien_toca() {
        PolicyCandidate comodin = new PolicyCandidate("p-any", "*", PolicyEffect.ALLOW, null, 1);
        PolicyCandidate porUsuario = new PolicyCandidate("p-user", "user:" + ACTOR, PolicyEffect.ALLOW, null, 1);
        PolicyCandidate porSubject = new PolicyCandidate("p-sub", "sub:idp-subject", PolicyEffect.ALLOW, null, 1);
        PolicyCandidate ajeno = new PolicyCandidate("p-otro", "user:" + UUID.randomUUID(), PolicyEffect.ALLOW, null, 1);
        PolicyContext ctx = context("SALES");

        assertThat(comodin.appliesTo(ctx)).isTrue();
        assertThat(porUsuario.appliesTo(ctx)).isTrue();
        assertThat(porSubject.appliesTo(ctx)).isTrue();
        assertThat(ajeno.appliesTo(ctx)).isFalse();
        assertThat(new PolicyCandidate("p-rol", "role:ADMIN", PolicyEffect.ALLOW, null, 1).appliesTo(ctx)).isFalse();
    }

    @Test
    void roleIn_permite_solo_a_los_roles_listados() {
        PolicyCondition condition = PolicyCondition.roleIn(List.of("SALES_MANAGER", "ADMIN"));
        List<PolicyCandidate> candidates = List.of(
                new PolicyCandidate("p1", "*", PolicyEffect.ALLOW, condition, 10));

        assertThat(PolicyEvaluator.evaluate(context("SALES_MANAGER"), candidates).allowed()).isTrue();
        assertThat(PolicyEvaluator.evaluate(context("SALES"), candidates).allowed()).isFalse();
    }

    @Test
    void in_compara_el_atributo_resuelto_sin_distinguir_mayusculas() {
        PolicyCondition condition = PolicyCondition.in("resource.territory", List.of("CO", "PE"));
        List<PolicyCandidate> candidates = List.of(new PolicyCandidate("p1", "role:SALES", PolicyEffect.ALLOW, condition, 10));

        assertThat(PolicyEvaluator.evaluate(context("SALES"), candidates).allowed()).isTrue();

        PolicyContext sinTerritorio = new PolicyContext(TENANT, ACTOR, "s", Set.of("SALES"), Map.of());
        PolicyDecision decision = PolicyEvaluator.evaluate(sinTerritorio, candidates);
        assertThat(decision.allowed()).isFalse();
        assertThat(decision.reason()).isEqualTo(PolicyDecision.NO_POLICY);
    }

    @Test
    void attrEquals_permite_solo_cuando_los_dos_atributos_coinciden() {
        PolicyCondition condition = PolicyCondition.attrEquals("actor.partnerId", "resource.partnerId");
        List<PolicyCandidate> candidates = List.of(new PolicyCandidate("p-reseller", "role:RESELLER", PolicyEffect.ALLOW, condition, 10));

        // El reseller A (P-A) intenta aprobar un descuento del partner B (P-B) del mismo tenant.
        assertThat(PolicyEvaluator.evaluate(context("RESELLER"), candidates).allowed()).isFalse();

        PolicyContext mismoPartner = new PolicyContext(TENANT, ACTOR, "s", Set.of("RESELLER"),
                Map.of("actor.partnerId", "P-A", "resource.partnerId", "P-A"));
        assertThat(PolicyEvaluator.evaluate(mismoPartner, candidates).allowed()).isTrue();
    }

    @Test
    void tenantMatch_exige_que_el_recurso_declare_el_mismo_tenant_del_token() {
        PolicyCondition condition = PolicyCondition.tenantMatch();
        List<PolicyCandidate> candidates = List.of(new PolicyCandidate("p1", "role:ADMIN", PolicyEffect.ALLOW, condition, 10));

        assertThat(PolicyEvaluator.evaluate(context("ADMIN"), candidates).allowed()).isTrue();

        PolicyContext otroTenant = new PolicyContext(TENANT, ACTOR, "s", Set.of("ADMIN"),
                Map.of("resource.tenantId", OTHER_TENANT.toString()));
        assertThat(PolicyEvaluator.evaluate(otroTenant, candidates).allowed()).isFalse();

        PolicyContext sinTenant = new PolicyContext(TENANT, ACTOR, "s", Set.of("ADMIN"), Map.of());
        assertThat(PolicyEvaluator.evaluate(sinTenant, candidates).allowed()).isFalse();
    }

    @Test
    void crossTenant_solo_aplica_a_platform_admin_sobre_recurso_de_otro_tenant_y_queda_marcado() {
        PolicyCandidate explicita = new PolicyCandidate("p-cross", "role:PLATFORM_ADMIN", PolicyEffect.ALLOW,
                PolicyCondition.crossTenant("soporte"), 0);
        PolicyContext plataforma = new PolicyContext(TENANT, ACTOR, "s", Set.of("PLATFORM_ADMIN"),
                Map.of("resource.tenantId", OTHER_TENANT.toString()));

        PolicyDecision decision = PolicyEvaluator.evaluate(plataforma, List.of(explicita));

        assertThat(decision.allowed()).isTrue();
        assertThat(decision.crossTenant()).isTrue();
        assertThat(decision.policyId()).isEqualTo("p-cross");

        // Sin el rol de plataforma la misma politica no autoriza nada, aunque el sujeto exista.
        PolicyContext otroRol = new PolicyContext(TENANT, ACTOR, "s", Set.of("SALES"),
                Map.of("resource.tenantId", OTHER_TENANT.toString()));
        assertThat(PolicyEvaluator.evaluate(otroRol, List.of(explicita)).allowed()).isFalse();

        // Con el recurso dentro del mismo tenant, la condicion crossTenant no aplica.
        PolicyContext mismoTenant = new PolicyContext(TENANT, ACTOR, "s", Set.of("PLATFORM_ADMIN"),
                Map.of("resource.tenantId", TENANT.toString()));
        assertThat(PolicyEvaluator.evaluate(mismoTenant, List.of(explicita)).allowed()).isFalse();
    }

    @Test
    void all_exige_todas_las_condiciones_y_any_basta_una() {
        PolicyCondition todas = PolicyCondition.all(List.of(
                PolicyCondition.roleIn(List.of("SALES_MANAGER")),
                PolicyCondition.in("resource.territory", List.of("PE"))));
        PolicyCondition alguna = PolicyCondition.any(List.of(
                PolicyCondition.roleIn(List.of("SALES_MANAGER")),
                PolicyCondition.in("resource.territory", List.of("CO"))));

        assertThat(todas.matches(context("SALES_MANAGER"))).isFalse();
        assertThat(alguna.matches(context("SALES_MANAGER"))).isTrue();
        assertThat(alguna.matches(context("SALES"))).isTrue();
        assertThat(PolicyCondition.all(List.of()).matches(context("SALES"))).isFalse();
    }
}
