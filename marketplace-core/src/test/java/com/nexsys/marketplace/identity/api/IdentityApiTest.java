package com.nexsys.marketplace.identity.api;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexsys.marketplace.identity.app.IdentityService;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import com.nexsys.marketplace.support.AbstractH2Test;
import com.nexsys.marketplace.support.TestAuth;
import com.nexsys.marketplace.support.TestAuthConfiguration;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * WF-12 sobre H2: contrato HTTP de identidad (401 sin token, sin tid o con token_version revocado),
 * {@code /me} con roles y permisos del tenant, RBAC de {@code ADMIN} en usuarios y credenciales,
 * secreto de API devuelto una sola vez y nunca en logs, y eventos de identidad en el outbox.
 * La RLS y la revocacion contra PostgreSQL real se prueban en {@code IdentityPostgresTest}.
 */
@AutoConfigureMockMvc
@Import(TestAuthConfiguration.class)
class IdentityApiTest extends AbstractH2Test {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TestAuth testAuth;

    @Autowired
    private IdentityService identityService;

    @Autowired
    private JdbcTemplate jdbc;

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void sin_token_me_responde_401_problem_json_con_correlation_id() throws Exception {
        mockMvc.perform(get("/api/v1/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.correlationId").isNotEmpty());
    }

    @Test
    void un_token_valido_sin_claim_tid_es_401() throws Exception {
        String token = testAuth.token(null, "idp-sin-tid", List.of("SALES"), 1);

        mockMvc.perform(get("/api/v1/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void un_token_con_token_version_distinto_o_identidad_ajena_es_401() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor actor = testAuth.actorFor(tenant, "SALES");

        // token_version 2 contra una cuenta en version 1: revocado.
        String revoked = testAuth.token(tenant, actor.subject(), List.of("SALES"), 2);
        mockMvc.perform(get("/api/v1/me").header("Authorization", "Bearer " + revoked))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

        // sujeto desconocido en el tenant.
        String unknown = testAuth.token(tenant, "idp-desconocido", List.of("SALES"), 1);
        mockMvc.perform(get("/api/v1/me").header("Authorization", "Bearer " + unknown))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void me_devuelve_identidad_roles_y_permisos_del_tenant() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor actor = testAuth.actorFor(tenant, "SALES");
        conceder(tenant, actor, "SALES", "quote:create");

        mockMvc.perform(get("/api/v1/me").header("Authorization", actor.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(actor.userId().toString()))
                .andExpect(jsonPath("$.tenantId").value(tenant.toString()))
                .andExpect(jsonPath("$.subject").value(actor.subject()))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.email").isNotEmpty())
                .andExpect(jsonPath("$.roles[0]").value("SALES"))
                .andExpect(jsonPath("$.permissions[0]").value("quote:create"))
                .andExpect(jsonPath("$.permissions.length()").value(1));
    }

    @Test
    void un_usuario_no_hereda_los_permisos_de_un_rol_de_otro_tenant() throws Exception {
        UUID tenantA = UUID.randomUUID();
        UUID tenantB = UUID.randomUUID();
        TestAuth.Actor actorA = testAuth.actorFor(tenantA, "SALES");
        TestAuth.Actor adminB = testAuth.actorFor(tenantB, "ADMIN");
        conceder(tenantA, actorA, "SALES", "quote:create");
        conceder(tenantB, adminB, "ADMIN", "discount:approve");

        // Token del usuario de A al que se le añade el rol ADMIN en el claim: los permisos salen de la
        // base del tenant de A, no del claim ni del rol homonimo de B.
        String forged = testAuth.token(tenantA, actorA.subject(), List.of("ADMIN"), 1);
        MvcResult result = mockMvc.perform(get("/api/v1/me").header("Authorization", "Bearer " + forged))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles.length()").value(1))
                .andExpect(jsonPath("$.roles[0]").value("SALES"))
                .andExpect(jsonPath("$.permissions.length()").value(1))
                .andExpect(jsonPath("$.permissions[0]").value("quote:create"))
                .andReturn();
        assertThat(result.getResponse().getContentAsString()).doesNotContain("discount:approve", "ADMIN");

        // El sujeto de B no existe en A: token con tid de A y sub de B -> 401.
        String crossTenant = testAuth.token(tenantA, adminB.subject(), List.of("ADMIN"), 1);
        mockMvc.perform(get("/api/v1/me").header("Authorization", "Bearer " + crossTenant))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void invitar_exige_rol_admin_y_escribe_user_invited_en_el_outbox() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor sales = testAuth.actorFor(tenant, "SALES");
        TestAuth.Actor admin = testAuth.newActor(tenant, "ADMIN");

        mockMvc.perform(post("/api/v1/users")
                        .header("Authorization", sales.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"nuevo@empresa.com\",\"displayName\":\"Nuevo\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        String email = "nuevo-" + UUID.randomUUID().toString().substring(0, 6) + "@empresa.com";
        MvcResult created = mockMvc.perform(post("/api/v1/users")
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"displayName\":\"Nuevo\",\"idpSubject\":\"idp-nuevo\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.roles.length()").value(0))
                .andReturn();
        UUID userId = UUID.fromString(json.readTree(created.getResponse().getContentAsString()).path("id").asText());

        assertThat(jdbc.queryForList("""
                SELECT event_type FROM outbox_event WHERE tenant_id = ? AND aggregate_id = ? ORDER BY aggregate_version
                """, String.class, tenant, userId)).containsExactly("UserInvited");
        assertThat(jdbc.queryForObject(
                "SELECT aggregate_version FROM outbox_event WHERE tenant_id = ? AND aggregate_id = ? AND event_type = 'UserInvited'",
                Integer.class, tenant, userId)).isEqualTo(1);

        mockMvc.perform(post("/api/v1/users")
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"displayName\":\"Duplicado\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    @Test
    void asignar_rol_y_revocar_acceso_emiten_eventos_y_el_token_revocado_deja_de_servir() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");

        String email = "target-" + UUID.randomUUID().toString().substring(0, 6) + "@empresa.com";
        String subject = "idp-target-" + UUID.randomUUID().toString().substring(0, 6);
        MvcResult created = mockMvc.perform(post("/api/v1/users")
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"displayName\":\"Target\",\"idpSubject\":\"" + subject + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        UUID userId = UUID.fromString(json.readTree(created.getResponse().getContentAsString()).path("id").asText());
        String targetToken = testAuth.token(tenant, subject, List.of("SALES"), 1);

        mockMvc.perform(get("/api/v1/me").header("Authorization", "Bearer " + targetToken))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/users/{id}/roles", userId)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roleCode\":\"sales\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles[0]").value("SALES"));

        mockMvc.perform(post("/api/v1/users/{id}/revoke-access", userId)
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Salida de la compania\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUSPENDED"))
                .andExpect(jsonPath("$.tokenVersion").value(2));

        // El token emitido antes de la revocacion ya no sirve en la siguiente peticion.
        mockMvc.perform(get("/api/v1/me").header("Authorization", "Bearer " + targetToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

        // Eventos del agregado UserAccount en orden de version 1, 2, 3.
        assertThat(jdbc.queryForList("""
                SELECT event_type FROM outbox_event WHERE tenant_id = ? AND aggregate_id = ? ORDER BY aggregate_version
                """, String.class, tenant, userId))
                .containsExactly("UserInvited", "RoleAssigned", "AccessRevoked");
        assertThat(jdbc.queryForObject(
                "SELECT token_version FROM user_account WHERE id = ?", Integer.class, userId)).isEqualTo(2);
    }

    @Test
    void la_credencial_de_api_devuelve_el_secreto_una_sola_vez_y_lo_guarda_hasheado_sin_logs() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor admin = testAuth.actorFor(tenant, "ADMIN");

        Logger logger = (Logger) LoggerFactory.getLogger("com.nexsys.marketplace");
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        String secret;
        UUID credentialId;
        try {
            MvcResult issued = mockMvc.perform(post("/api/v1/api-credentials")
                            .header("Authorization", admin.bearer())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"ERP sync\",\"scopes\":[\"orders:read\",\"catalog:read\"]}"))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.name").value("ERP sync"))
                    .andExpect(jsonPath("$.clientId").isNotEmpty())
                    .andExpect(jsonPath("$.scopes[0]").value("catalog:read"))
                    .andExpect(jsonPath("$.scopes[1]").value("orders:read"))
                    .andExpect(jsonPath("$.secret").isNotEmpty())
                    .andReturn();
            JsonNode body = json.readTree(issued.getResponse().getContentAsString());
            secret = body.path("secret").asText();
            credentialId = UUID.fromString(body.path("id").asText());
            assertThat(secret).hasSizeGreaterThanOrEqualTo(40);
            assertThat(issued.getResponse().getContentAsString()).doesNotContain("secretHash", "secret_hash", "$2");
        } finally {
            logger.detachAppender(appender);
        }

        String storedHash = jdbc.queryForObject(
                "SELECT secret_hash FROM api_credential WHERE id = ?", String.class, credentialId);
        assertThat(storedHash).startsWith("$2").isNotEqualTo(secret);
        assertThat(storedHash).doesNotContain(secret);
        assertThat(appender.list).allSatisfy(event ->
                assertThat(event.getFormattedMessage()).doesNotContain(secret));

        // La credencial guardada verifica el secreto; exponer el hash no lo hace verificable.
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM api_credential WHERE id = ? AND secret_hash <> ?", Integer.class, credentialId, secret))
                .isEqualTo(1);

        MvcResult rotated = mockMvc.perform(post("/api/v1/api-credentials/{id}/rotate", credentialId)
                        .header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.secret").isNotEmpty())
                .andReturn();
        String newSecret = json.readTree(rotated.getResponse().getContentAsString()).path("secret").asText();
        assertThat(newSecret).isNotEqualTo(secret);

        // Rotacion: el hash anterior queda como clave en gracia con vencimiento.
        assertThat(jdbc.queryForObject("SELECT previous_secret_hash FROM api_credential WHERE id = ?",
                String.class, credentialId)).isEqualTo(storedHash);
        assertThat(jdbc.queryForObject("SELECT previous_secret_expires_at IS NOT NULL FROM api_credential WHERE id = ?",
                Boolean.class, credentialId)).isTrue();

        mockMvc.perform(delete("/api/v1/api-credentials/{id}", credentialId)
                        .header("Authorization", admin.bearer()))
                .andExpect(status().isNoContent());
        mockMvc.perform(post("/api/v1/api-credentials/{id}/rotate", credentialId)
                        .header("Authorization", admin.bearer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ILLEGAL_STATE_TRANSITION"));
    }

    @Test
    void el_emisor_local_emite_tokens_validos_y_valida_la_solicitud() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor actor = testAuth.actorFor(tenant, "SALES");

        MvcResult issued = mockMvc.perform(post("/api/v1/auth/local-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"subject":"%s","tenantId":"%s","roles":["SALES"],"tokenVersion":1}
                                """.formatted(actor.subject(), tenant)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andReturn();
        String token = json.readTree(issued.getResponse().getContentAsString()).path("accessToken").asText();

        mockMvc.perform(get("/api/v1/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(actor.userId().toString()));

        mockMvc.perform(post("/api/v1/auth/local-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenantId\":\"" + tenant + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void el_contrato_openapi_sigue_siendo_publico() throws Exception {
        mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
    }

    private void conceder(UUID tenant, TestAuth.Actor actor, String roleCode, String permissionCode) {
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(tenant)) {
            identityService.grantPermission(roleCode, permissionCode, actor.userId());
        }
    }
}
