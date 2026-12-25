package com.nexsys.marketplace.identity.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexsys.marketplace.identity.app.IdentityService;
import com.nexsys.marketplace.identity.app.InviteUserRequest;
import com.nexsys.marketplace.identity.app.UserResponse;
import com.nexsys.marketplace.identity.domain.ApiCredential;
import com.nexsys.marketplace.identity.domain.ApiCredentialRepository;
import com.nexsys.marketplace.identity.domain.SecretHasher;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import com.nexsys.marketplace.support.AbstractPostgresTest;
import com.nexsys.marketplace.support.TestAuth;
import com.nexsys.marketplace.support.TestAuthConfiguration;
import com.nexsys.marketplace.tenancy.app.CreateTenantRequest;
import com.nexsys.marketplace.tenancy.app.TenantService;
import com.nexsys.marketplace.tenancy.domain.TenantType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * WF-12 sobre PostgreSQL real (V8 aplicada por Flyway, RLS con {@code marketplace_app}): aislamiento
 * de cuentas, roles, permisos y credenciales entre tenants; revocacion real por {@code token_version}
 * en la siguiente peticion; dos claves activas en rotacion verificadas con BCrypt; y mismo
 * {@code sub} del IdP en dos tenants distintos son dos usuarios distintos.
 */
@AutoConfigureMockMvc
@Import(TestAuthConfiguration.class)
class IdentityPostgresTest extends AbstractPostgresTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TestAuth testAuth;

    @Autowired
    private TenantService tenantService;

    @Autowired
    private IdentityService identityService;

    @Autowired
    private ApiCredentialRepository credentials;

    @Autowired
    private SecretHasher hasher;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TransactionTemplate transactions;

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void rls_aisla_cuentas_roles_permisos_y_credenciales_entre_tenants() throws Exception {
        UUID a = crearTenant("IDR");
        UUID b = crearTenant("IDR");
        TestAuth.Actor actorA = testAuth.newActor(a, "SALES");
        conceder(a, "SALES", "quote:create", actorA.userId());
        testAuth.newActor(b, "ADMIN");

        assertThat(contarEnTenant(a, "SELECT count(*) FROM user_account WHERE id = ?", actorA.userId())).isEqualTo(1);
        assertThat(contarEnTenant(b, "SELECT count(*) FROM user_account WHERE id = ?", actorA.userId())).isZero();
        assertThat(contarEnTenant(b, "SELECT count(*) FROM user_account WHERE tenant_id = ?", a)).isZero();
        assertThat(contarEnTenant(b, "SELECT count(*) FROM user_role WHERE user_id = ?", actorA.userId())).isZero();
        assertThat(contarEnTenant(b, "SELECT count(*) FROM permission WHERE tenant_id = ?", a)).isZero();
        assertThat(contarEnTenant(b, "SELECT count(*) FROM role_permission WHERE tenant_id = ?", a)).isZero();

        // Escritura cruzada: insertar una cuenta del tenant A con app.tenant_id=B la rechaza la politica WITH CHECK.
        assertThatThrownBy(() -> ejecutarEnTenant(b, () -> jdbc.update("""
                INSERT INTO user_account (id, tenant_id, email, display_name, status)
                VALUES (?, ?, 'cruzado@a.local', 'Cruzado', 'ACTIVE')
                """, UUID.randomUUID(), a))).isInstanceOf(DataAccessException.class);

        // La credencial de A no se ve desde B.
        TestAuth.Actor adminA = testAuth.newActor(a, "ADMIN");
        String body = "{\"name\":\"ERP\",\"scopes\":[\"orders:read\"]}";
        MvcResult issued = mockMvc.perform(post("/api/v1/api-credentials")
                        .header("Authorization", adminA.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();
        UUID credentialId = UUID.fromString(json.readTree(issued.getResponse().getContentAsString()).path("id").asText());
        assertThat(contarEnTenant(a, "SELECT count(*) FROM api_credential WHERE id = ?", credentialId)).isEqualTo(1);
        assertThat(contarEnTenant(b, "SELECT count(*) FROM api_credential WHERE id = ?", credentialId)).isZero();
    }

    @Test
    void revocar_acceso_invalida_el_token_en_la_siguiente_peticion_y_deja_la_cadena_de_eventos() throws Exception {
        UUID tenant = crearTenant("REV");
        TestAuth.Actor admin = testAuth.newActor(tenant, "ADMIN");
        TestAuth.Actor actor = testAuth.newActor(tenant, "SALES");

        mockMvc.perform(get("/api/v1/me").header("Authorization", actor.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles[0]").value("SALES"));

        mockMvc.perform(post("/api/v1/users/{id}/revoke-access", actor.userId())
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Salida de la compania\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUSPENDED"))
                .andExpect(jsonPath("$.tokenVersion").value(2));

        // Mismo token, siguiente peticion: 401 porque token_version ya no coincide.
        mockMvc.perform(get("/api/v1/me").header("Authorization", actor.bearer()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

        assertThat(consultarEnTenant(tenant, Integer.class,
                "SELECT token_version FROM user_account WHERE id = ?", actor.userId())).isEqualTo(2);
        assertThat(listarEnTenant(tenant, """
                SELECT event_type FROM outbox_event WHERE aggregate_id = ? ORDER BY aggregate_version
                """, actor.userId())).containsExactly("UserInvited", "RoleAssigned", "AccessRevoked");
    }

    @Test
    void la_credencial_rota_conserva_dos_claves_reales_y_la_anterior_vence() throws Exception {
        UUID tenant = crearTenant("CRE");
        TestAuth.Actor admin = testAuth.newActor(tenant, "ADMIN");

        MvcResult issued = mockMvc.perform(post("/api/v1/api-credentials")
                        .header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"ERP sync\",\"scopes\":[\"orders:read\",\"invoices:write\"]}"))
                .andExpect(status().isCreated())
                .andReturn();
        String firstSecret = json.readTree(issued.getResponse().getContentAsString()).path("secret").asText();
        UUID id = UUID.fromString(json.readTree(issued.getResponse().getContentAsString()).path("id").asText());

        MvcResult rotated = mockMvc.perform(post("/api/v1/api-credentials/{id}/rotate", id)
                        .header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andReturn();
        String secondSecret = json.readTree(rotated.getResponse().getContentAsString()).path("secret").asText();
        assertThat(secondSecret).isNotEqualTo(firstSecret);

        ApiCredential stored = credencialEnTenant(tenant, id);
        assertThat(stored.getSecretHash()).startsWith("$2").isNotEqualTo(secondSecret).doesNotContain(firstSecret);
        assertThat(stored.getPreviousSecretHash()).isNotBlank().isNotEqualTo(firstSecret);
        Instant now = Instant.now();
        assertThat(stored.verify(hasher, secondSecret, now)).isTrue();
        assertThat(stored.verify(hasher, firstSecret, now)).as("clave anterior dentro de la gracia").isTrue();

        // Vencida la gracia, la clave anterior deja de verificar; la vigente sigue valiendo.
        ejecutarEnTenant(tenant, () -> jdbc.update(
                "UPDATE api_credential SET previous_secret_expires_at = now() - interval '1 minute' WHERE id = ?", id));
        ApiCredential expired = credencialEnTenant(tenant, id);
        assertThat(expired.verify(hasher, firstSecret, Instant.now())).isFalse();
        assertThat(expired.verify(hasher, secondSecret, Instant.now())).isTrue();
    }

    @Test
    void el_mismo_sujeto_del_idp_en_dos_tenants_son_dos_usuarios_y_no_cruzan() throws Exception {
        UUID a = crearTenant("SUB");
        UUID b = crearTenant("SUB");
        TestAuth.Actor actorB = testAuth.newActor(b, "SALES");

        // Con tid de A y el sub de B: A no conoce ese sujeto -> 401.
        String crossTenant = testAuth.token(a, actorB.subject(), List.of("SALES"), 1);
        mockMvc.perform(get("/api/v1/me").header("Authorization", "Bearer " + crossTenant))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

        // El mismo sub dado de alta en A es otro usuario (id distinto) y /me devuelve el de A.
        UUID userInA;
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(a)) {
            UserResponse invited = identityService.invite(new InviteUserRequest(
                    "mismo@a.local", "Mismo sujeto", actorB.subject()), null);
            userInA = invited.id();
        }
        assertThat(userInA).isNotEqualTo(actorB.userId());

        mockMvc.perform(get("/api/v1/me").header("Authorization", "Bearer " + crossTenant))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(userInA.toString()))
                .andExpect(jsonPath("$.tenantId").value(a.toString()));
    }

    private UUID crearTenant(String prefix) {
        String code = prefix + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        return tenantService.create(new CreateTenantRequest(
                code, "Tenant " + prefix, TenantType.RESELLER, "COP", "America/Bogota")).id();
    }

    private void conceder(UUID tenant, String roleCode, String permissionCode, UUID actorId) {
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(tenant)) {
            identityService.grantPermission(roleCode, permissionCode, actorId);
        }
    }

    private ApiCredential credencialEnTenant(UUID tenantId, UUID credentialId) {
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(tenantId)) {
            return transactions.execute(status -> credentials.findById(tenantId, credentialId).orElseThrow());
        }
    }

    private <T> T enTenant(UUID tenantId, java.util.function.Supplier<T> action) {
        return transactions.execute(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenantId.toString());
            return action.get();
        });
    }

    private void ejecutarEnTenant(UUID tenantId, Runnable action) {
        transactions.executeWithoutResult(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenantId.toString());
            action.run();
        });
    }

    private int contarEnTenant(UUID tenantId, String sql, Object... args) {
        Integer count = enTenant(tenantId, () -> jdbc.queryForObject(sql, Integer.class, args));
        return count == null ? 0 : count;
    }

    private <T> T consultarEnTenant(UUID tenantId, Class<T> type, String sql, Object... args) {
        return enTenant(tenantId, () -> jdbc.queryForObject(sql, type, args));
    }

    private List<String> listarEnTenant(UUID tenantId, String sql, Object... args) {
        return enTenant(tenantId, () -> jdbc.queryForList(sql, String.class, args));
    }
}
