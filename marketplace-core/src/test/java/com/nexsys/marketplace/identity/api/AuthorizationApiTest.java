package com.nexsys.marketplace.identity.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexsys.marketplace.identity.domain.ActorAttributesResolver;
import com.nexsys.marketplace.shared.security.PolicyAttributes;
import com.nexsys.marketplace.shared.security.RequiresPolicy;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import com.nexsys.marketplace.support.AbstractH2Test;
import com.nexsys.marketplace.support.TestAuth;
import com.nexsys.marketplace.support.TestAuthConfiguration;
import com.nexsys.marketplace.tenancy.app.CreateTenantRequest;
import com.nexsys.marketplace.tenancy.app.TenantService;
import com.nexsys.marketplace.tenancy.domain.TenantType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * WF-13 sobre H2: contrato HTTP de la autorizacion por politica y por atributo. Cubre la matriz rol x
 * accion en los endpoints reales, {@code 403 NOT_AUTHORIZED} frente a {@code 403 FORBIDDEN}, la politica
 * DENY del tenant, el reseller que no aprueba descuentos de otro partner, los roles efectivos tomados
 * de la base (no del claim), el acceso cross-tenant explicito de {@code PLATFORM_ADMIN} y la auditoria
 * del intento denegado. La RLS de {@code access_policy} se prueba en {@code AuthorizationPostgresTest}.
 */
@AutoConfigureMockMvc
@Import({TestAuthConfiguration.class, AuthorizationApiTest.ProbeConfiguration.class})
class AuthorizationApiTest extends AbstractH2Test {

    /** partnerId simulado por subject del actor: el resolver real llega con WF-07 (partner). */
    static final Map<String, String> PARTNER_BY_SUBJECT = new ConcurrentHashMap<>();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TestAuth testAuth;

    @Autowired
    private TenantService tenantService;

    @Autowired
    private JdbcTemplate jdbc;

    private final ObjectMapper json = new ObjectMapper();

    @BeforeEach
    void limpiarPartners() {
        PARTNER_BY_SUBJECT.clear();
    }

    @Test
    void definir_una_politica_exige_admin_y_la_devuelve_normalizada() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");
        TestAuth.Actor sales = testAuth.actorFor(tenant, "SALES");

        // Sin el rol ADMIN: el RBAC responde 403 FORBIDDEN antes de evaluar la politica.
        mockMvc.perform(post("/api/v1/access-policies")
                        .header("Authorization", sales.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(politica(" role: sales_manager ", "discount", "approve", "ALLOW", null)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        MvcResult created = mockMvc.perform(post("/api/v1/access-policies")
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(politica(" role: sales_manager ", "Discount", "Approve", "ALLOW",
                                "{\"type\":\"attrEquals\",\"left\":\"actor.partnerId\",\"right\":\"resource.partnerId\"}")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.subject").value("role:SALES_MANAGER"))
                .andExpect(jsonPath("$.resource").value("discount"))
                .andExpect(jsonPath("$.action").value("approve"))
                .andExpect(jsonPath("$.effect").value("ALLOW"))
                .andExpect(jsonPath("$.condition.type").value("attrEquals"))
                .andExpect(jsonPath("$.condition.left").value("actor.partnerId"))
                .andReturn();
        String policyId = json.readTree(created.getResponse().getContentAsString()).path("id").asText();

        mockMvc.perform(get("/api/v1/access-policies").header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(policyId));
    }

    @Test
    void una_condicion_invalida_es_400_validation_failed() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");

        mockMvc.perform(post("/api/v1/access-policies")
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(politica("role:SALES", "discount", "approve", "ALLOW", "{\"type\":\"siempre\"}")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("no soportado")));
    }

    @Test
    void una_politica_deny_sobre_la_matriz_base_responde_403_not_authorized_y_audita_el_intento() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");

        mockMvc.perform(post("/api/v1/access-policies")
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(politica("role:ADMIN", "user", "invite", "DENY", null)))
                .andExpect(status().isCreated());

        String correlationId = "corr-deny-" + UUID.randomUUID().toString().substring(0, 8);
        mockMvc.perform(post("/api/v1/users")
                        .header("Authorization", admin.bearer())
                        .header("X-Correlation-Id", correlationId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"nuevo@test.local\",\"displayName\":\"Nuevo\"}"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("NOT_AUTHORIZED"))
                .andExpect(jsonPath("$.correlationId").value(correlationId));

        Map<String, Object> audit = jdbc.queryForMap("""
                select action, resource_type, actor_id, correlation_id
                from audit_event where tenant_id = ? and action = 'AuthorizationDenied'
                order by occurred_at desc limit 1
                """, tenant);
        assertThat(audit.get("action")).isEqualTo("AuthorizationDenied");
        assertThat(audit.get("actor_id")).isEqualTo(admin.userId());
        assertThat(audit.get("correlation_id")).isEqualTo(correlationId);
        // El usuario no se creo: la denegacion no tiene efectos.
        assertThat(jdbc.queryForObject("select count(*) from user_account where tenant_id = ?", Integer.class, tenant))
                .isEqualTo(1);
    }

    @Test
    void el_reseller_a_no_aprueba_el_descuento_de_otro_partner_del_mismo_tenant() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");
        TestAuth.Actor resellerA = testAuth.newActor(tenant, "RESELLER");
        TestAuth.Actor resellerB = testAuth.newActor(tenant, "RESELLER");
        PARTNER_BY_SUBJECT.put(resellerA.subject(), "P-A");
        PARTNER_BY_SUBJECT.put(resellerB.subject(), "P-B");

        mockMvc.perform(post("/api/v1/access-policies")
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(politica("role:RESELLER", "discount", "approve", "ALLOW",
                                "{\"type\":\"attrEquals\",\"left\":\"actor.partnerId\",\"right\":\"resource.partnerId\"}")))
                .andExpect(status().isCreated());

        // A sobre el partner de B: 403 NOT_AUTHORIZED.
        mockMvc.perform(post("/api/v1/_test/discounts/approve")
                        .header("Authorization", resellerA.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"partnerId\":\"P-B\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_AUTHORIZED"));

        // A sobre el partner de A y B sobre el de B: permitidos por la politica con condicion.
        mockMvc.perform(post("/api/v1/_test/discounts/approve")
                        .header("Authorization", resellerA.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"partnerId\":\"P-A\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approved").value(true));
        mockMvc.perform(post("/api/v1/_test/discounts/approve")
                        .header("Authorization", resellerB.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"partnerId\":\"P-B\"}"))
                .andExpect(status().isOk());

        assertThat(jdbc.queryForObject("""
                select count(*) from audit_event where tenant_id = ? and action = 'AuthorizationDenied'
                """, Integer.class, tenant)).isEqualTo(1);
    }

    @Test
    void los_roles_efectivos_salen_de_la_base_del_tenant_y_no_del_claim() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor sales = testAuth.actorFor(tenant, "SALES");

        // Token con ADMIN añadido al claim: el RBAC (@PreAuthorize) pasa, la politica mira la base y deniega.
        String forged = testAuth.token(tenant, sales.subject(), List.of("ADMIN", "SALES"), 1);
        mockMvc.perform(post("/api/v1/users")
                        .header("Authorization", "Bearer " + forged)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"falso@test.local\",\"displayName\":\"Falso\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_AUTHORIZED"));

        // Con su rol real (SALES) en un endpoint sin RBAC de rol, la matriz base si lo permite.
        mockMvc.perform(get("/api/v1/orders/{id}", UUID.randomUUID()).header("Authorization", sales.bearer()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void una_politica_deny_del_tenant_bloquea_crear_orden_aunque_la_matriz_base_lo_permita() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");
        TestAuth.Actor sales = testAuth.actorFor(tenant, "SALES");

        mockMvc.perform(post("/api/v1/access-policies")
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(politica("role:SALES", "order", "create", "DENY", null)))
                .andExpect(status().isCreated());

        String key = UUID.randomUUID().toString();
        mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", sales.bearer())
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orden(UUID.randomUUID())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_AUTHORIZED"));

        // La denegacion revierte la transaccion de idempotencia: no queda registro ni orden.
        assertThat(jdbc.queryForObject("select count(*) from idempotency_record where tenant_id = ?", Integer.class, tenant))
                .isZero();
        assertThat(jdbc.queryForObject("select count(*) from sales_order where tenant_id = ?", Integer.class, tenant))
                .isZero();
        assertThat(jdbc.queryForObject("""
                select count(*) from audit_event where tenant_id = ? and action = 'AuthorizationDenied'
                """, Integer.class, tenant)).isEqualTo(1);
    }

    @Test
    void platform_admin_cruzando_tenant_exige_politica_explicita_y_deja_auditoria() throws Exception {
        String code = "PLAT-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        UUID plataforma = tenantService.create(new CreateTenantRequest(
                code, "Plataforma Nexsys", TenantType.NEXSYS, "COP", "America/Bogota")).id();
        TestAuth.Actor adminPlataforma = testAuth.newActor(plataforma, "ADMIN");
        TestAuth.Actor visorPlataforma = testAuth.newActor(plataforma, "VIEWER");
        TestAuth.Actor platformAdmin = testAuth.newActor(plataforma, "PLATFORM_ADMIN");
        UUID otroTenant = UUID.randomUUID();

        // Sin politica explicita, el acceso a un recurso de otro tenant se deniega.
        mockMvc.perform(post("/api/v1/_test/discounts/approve")
                        .header("Authorization", platformAdmin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"partnerId\":\"P-1\",\"tenantId\":\"" + otroTenant + "\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_AUTHORIZED"));

        mockMvc.perform(post("/api/v1/access-policies")
                        .header("Authorization", adminPlataforma.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(politica("role:PLATFORM_ADMIN", "discount", "approve", "ALLOW",
                                "{\"type\":\"crossTenant\",\"reason\":\"soporte\"}")))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/_test/discounts/approve")
                        .header("Authorization", platformAdmin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"partnerId\":\"P-1\",\"tenantId\":\"" + otroTenant + "\"}"))
                .andExpect(status().isOk());

        // Otro rol del mismo tenant no hereda el acceso cruzado.
        mockMvc.perform(post("/api/v1/_test/discounts/approve")
                        .header("Authorization", visorPlataforma.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"partnerId\":\"P-1\",\"tenantId\":\"" + otroTenant + "\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_AUTHORIZED"));

        assertThat(jdbc.queryForObject("""
                select count(*) from audit_event where tenant_id = ? and action = 'CrossTenantAccess'
                """, Integer.class, plataforma)).isEqualTo(1);
    }

    private static String politica(String subject, String resource, String action, String effect, String condition) {
        return """
                {"subject":"%s","resource":"%s","action":"%s","effect":"%s","priority":100%s}
                """.formatted(subject, resource, action, effect,
                condition == null ? "" : ",\"condition\":" + condition);
    }

    private static String orden(UUID partnerId) {
        return """
                {"partnerId":"%s","currency":"COP","lines":[{"skuId":"%s","quantity":1,"unitPrice":100000,
                "discountAmount":0,"taxAmount":0,"termMonths":12}]}
                """.formatted(partnerId, UUID.randomUUID());
    }

    /** Controlador sonda para ejercer {@code @RequiresPolicy} con atributos del recurso. */
    @RestController
    static class DiscountProbeController {

        @PostMapping("/api/v1/_test/discounts/approve")
        @RequiresPolicy(resource = "discount", action = "approve")
        public Map<String, Object> approve(@RequestBody DiscountApprovalRequest request) {
            Map<String, Object> response = new LinkedHashMap<>();
            response.put("approved", true);
            response.put("partnerId", request.partnerId());
            return response;
        }
    }

    record DiscountApprovalRequest(String partnerId, String tenantId) implements PolicyAttributes {

        @Override
        public Map<String, Object> policyAttributes() {
            Map<String, Object> attributes = new LinkedHashMap<>();
            if (partnerId != null) {
                attributes.put("partnerId", partnerId);
            }
            if (tenantId != null) {
                attributes.put("tenantId", tenantId);
            }
            return attributes;
        }
    }

    @TestConfiguration
    static class ProbeConfiguration {

        @Bean
        DiscountProbeController discountProbeController() {
            return new DiscountProbeController();
        }

        @Bean
        @Primary
        ActorAttributesResolver testActorAttributesResolver() {
            return (tenantId, userId, subject) -> {
                String partnerId = subject == null ? null : PARTNER_BY_SUBJECT.get(subject);
                return partnerId == null ? Map.of() : Map.of("partnerId", partnerId);
            };
        }
    }
}
