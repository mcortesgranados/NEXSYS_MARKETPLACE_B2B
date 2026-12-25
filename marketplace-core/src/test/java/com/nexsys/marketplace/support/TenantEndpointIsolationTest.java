package com.nexsys.marketplace.support;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexsys.marketplace.shared.idempotency.app.IdempotencyService;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * P-07 / WF-13: {@code TenantIsolationTest} parametrizado por endpoint. Para cada endpoint que recibe
 * un id, el tenant B (con rol ADMIN, que tiene todos los permisos de la matriz) pide un recurso real
 * del tenant A y recibe {@code 404 NOT_FOUND} (no 403: no se revela existencia) sin efectos: el recurso
 * de A queda igual. La RLS de fondo se prueba en PostgreSQL; aqui se cubre el contrato HTTP.
 */
@AutoConfigureMockMvc
@Import(TestAuthConfiguration.class)
class TenantEndpointIsolationTest extends AbstractH2Test {

    /** Endpoints con id de recurso: metodo, ruta y como se prepara un recurso real en el tenant A. */
    enum CrossTenantEndpoint {
        ORDER_READ("GET", "/api/v1/orders/{id}"),
        ORDER_CONFIRM("POST", "/api/v1/orders/{id}/confirm"),
        ORDER_CANCEL("POST", "/api/v1/orders/{id}/cancel"),
        USER_ASSIGN_ROLE("POST", "/api/v1/users/{id}/roles"),
        USER_REVOKE("POST", "/api/v1/users/{id}/revoke-access"),
        CREDENTIAL_ROTATE("POST", "/api/v1/api-credentials/{id}/rotate"),
        CREDENTIAL_REVOKE("DELETE", "/api/v1/api-credentials/{id}"),
        OUTBOX_REPLAY("POST", "/api/v1/integrations/outbox/{id}/replay");

        private final String method;
        private final String path;

        CrossTenantEndpoint(String method, String path) {
            this.method = method;
            this.path = path;
        }

        MockHttpServletRequestBuilder attack(UUID resourceId, TestAuth.Actor actor) {
            MockHttpServletRequestBuilder builder = request(HttpMethod.valueOf(method), path, resourceId)
                    .header("Authorization", actor.bearer());
            if (this == USER_ASSIGN_ROLE) {
                builder.contentType(MediaType.APPLICATION_JSON).content("{\"roleCode\":\"ADMIN\"}");
            }
            return builder;
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TestAuth testAuth;

    @Autowired
    private JdbcTemplate jdbc;

    private final ObjectMapper json = new ObjectMapper();

    @ParameterizedTest(name = "{0}")
    @EnumSource(CrossTenantEndpoint.class)
    void el_tenant_b_recibe_404_sin_efectos_sobre_el_recurso_del_tenant_a(CrossTenantEndpoint endpoint)
            throws Exception {
        UUID tenantA = UUID.randomUUID();
        UUID tenantB = UUID.randomUUID();
        TestAuth.Actor adminA = testAuth.actorFor(tenantA, "ADMIN");
        TestAuth.Actor adminB = testAuth.actorFor(tenantB, "ADMIN");

        UUID resourceId = crearRecurso(endpoint, tenantA, adminA);
        String before = firma(endpoint, resourceId);

        mockMvc.perform(endpoint.attack(resourceId, adminB))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));

        // Sin efectos: el recurso de A sigue en el mismo estado.
        assertThat(firma(endpoint, resourceId)).as("estado del recurso tras el intento cruzado").isEqualTo(before);
    }

    private UUID crearRecurso(CrossTenantEndpoint endpoint, UUID tenantA, TestAuth.Actor adminA) throws Exception {
        return switch (endpoint) {
            case ORDER_READ, ORDER_CONFIRM, ORDER_CANCEL -> crearOrden(tenantA, adminA);
            case USER_ASSIGN_ROLE, USER_REVOKE -> crearUsuario(tenantA, adminA);
            case CREDENTIAL_ROTATE, CREDENTIAL_REVOKE -> crearCredencial(tenantA, adminA);
            case OUTBOX_REPLAY -> crearEventoDeOutbox(tenantA, adminA);
        };
    }

    private UUID crearOrden(UUID tenant, TestAuth.Actor actor) throws Exception {
        MvcResult result = mockMvc.perform(request(HttpMethod.POST, "/api/v1/orders")
                        .header("Authorization", actor.bearer())
                        .header(IdempotencyService.HEADER, UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"partnerId":"%s","currency":"COP","lines":[{"skuId":"%s","quantity":1,
                                "unitPrice":100000,"discountAmount":0,"taxAmount":0,"termMonths":12}]}
                                """.formatted(UUID.randomUUID(), UUID.randomUUID())))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(json.readTree(result.getResponse().getContentAsString()).path("id").asText());
    }

    private UUID crearUsuario(UUID tenant, TestAuth.Actor actor) throws Exception {
        MvcResult result = mockMvc.perform(request(HttpMethod.POST, "/api/v1/users")
                        .header("Authorization", actor.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"aislado-%s@test.local","displayName":"Aislado"}
                                """.formatted(UUID.randomUUID().toString().substring(0, 8))))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(json.readTree(result.getResponse().getContentAsString()).path("id").asText());
    }

    private UUID crearCredencial(UUID tenant, TestAuth.Actor actor) throws Exception {
        MvcResult result = mockMvc.perform(request(HttpMethod.POST, "/api/v1/api-credentials")
                        .header("Authorization", actor.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"integracion-aislada\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(json.readTree(result.getResponse().getContentAsString()).path("id").asText());
    }

    private UUID crearEventoDeOutbox(UUID tenant, TestAuth.Actor actor) throws Exception {
        UUID orderId = crearOrden(tenant, actor);
        return jdbc.queryForObject("""
                select id from outbox_event where tenant_id = ? and aggregate_id = ?
                order by created_at asc limit 1
                """, UUID.class, tenant, orderId);
    }

    private String firma(CrossTenantEndpoint endpoint, UUID resourceId) {
        return switch (endpoint) {
            case ORDER_READ, ORDER_CONFIRM, ORDER_CANCEL ->
                    jdbc.queryForObject("select status from sales_order where id = ?", String.class, resourceId);
            case USER_ASSIGN_ROLE, USER_REVOKE -> String.valueOf(jdbc.queryForObject(
                    "select count(*) from user_role where user_id = ?", Integer.class, resourceId));
            case CREDENTIAL_ROTATE, CREDENTIAL_REVOKE -> jdbc.queryForObject("""
                    select status || ':' || coalesce(previous_secret_hash, '-') from api_credential where id = ?
                    """, String.class, resourceId);
            case OUTBOX_REPLAY ->
                    jdbc.queryForObject("select status from outbox_event where id = ?", String.class, resourceId);
        };
    }
}
