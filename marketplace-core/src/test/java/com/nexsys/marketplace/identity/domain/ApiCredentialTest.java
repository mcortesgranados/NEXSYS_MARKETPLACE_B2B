package com.nexsys.marketplace.identity.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ApiCredentialTest {

    private static final UUID TENANT = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final String CLIENT_ID = "mc_0123456789abcdef01234567";

    /** Hasher determinista para el dominio puro (el real es BCrypt en infra). */
    private static final SecretHasher FAKE = new SecretHasher() {
        @Override
        public String hash(String rawSecret) {
            return "h:" + rawSecret;
        }

        @Override
        public boolean matches(String rawSecret, String encodedHash) {
            return encodedHash != null && encodedHash.equals("h:" + rawSecret);
        }
    };

    @Test
    void emitir_normaliza_scopes_y_solo_guarda_el_hash() {
        ApiCredential credential = ApiCredential.issue(UUID.randomUUID(), TENANT, " ERP sync ",
                CLIENT_ID, FAKE.hash("s3cr3t"), Arrays.asList("Orders:Read", "catalog:read", "orders:read"), null, null);

        assertThat(credential.getName()).isEqualTo("ERP sync");
        assertThat(credential.getScopes()).containsExactly("catalog:read", "orders:read");
        assertThat(credential.getSecretHash()).isEqualTo("h:s3cr3t").isNotEqualTo("s3cr3t");
        assertThat(credential.getStatus()).isEqualTo(ApiCredentialStatus.ACTIVE);
        assertThat(credential.verify(FAKE, "s3cr3t", Instant.now())).isTrue();
        assertThat(credential.verify(FAKE, "otro", Instant.now())).isFalse();
    }

    @Test
    void emitir_rechaza_nombre_vacio_client_id_invalido_y_scope_invalido() {
        assertThatThrownBy(() -> ApiCredential.issue(UUID.randomUUID(), TENANT, " ", CLIENT_ID, "h", List.of(), null, null))
                .isInstanceOf(DomainException.class)
                .extracting(ex -> ((DomainException) ex).errorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED);
        assertThatThrownBy(() -> ApiCredential.issue(UUID.randomUUID(), TENANT, "erp", "no-valido", "h", List.of(), null, null))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> ApiCredential.issue(UUID.randomUUID(), TENANT, "erp", CLIENT_ID, "h",
                List.of("Sc op!"), null, null))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void rotar_conserva_el_hash_anterior_dentro_de_la_ventana_de_gracia() {
        Instant now = Instant.parse("2026-12-25T10:00:00Z");
        ApiCredential credential = ApiCredential.issue(UUID.randomUUID(), TENANT, "ERP", CLIENT_ID, FAKE.hash("viejo"),
                List.of("orders:read"), null, null);
        String oldHash = credential.getSecretHash();

        credential.rotate(FAKE.hash("nuevo"), now.plus(24, ChronoUnit.HOURS), null);

        assertThat(credential.getSecretHash()).isEqualTo("h:nuevo");
        assertThat(credential.getPreviousSecretHash()).isEqualTo(oldHash);
        assertThat(credential.verify(FAKE, "nuevo", now)).isTrue();
        assertThat(credential.verify(FAKE, "viejo", now)).as("clave anterior en gracia").isTrue();
        assertThat(credential.verify(FAKE, "viejo", now.plus(25, ChronoUnit.HOURS)))
                .as("clave anterior vencida").isFalse();
    }

    @Test
    void una_credencial_vencida_o_revocada_no_verifica_y_la_revocada_no_rota() {
        Instant now = Instant.parse("2026-12-25T10:00:00Z");
        ApiCredential expired = ApiCredential.issue(UUID.randomUUID(), TENANT, "ERP", CLIENT_ID, FAKE.hash("s"),
                List.of(), now.minusSeconds(1), null);
        assertThat(expired.verify(FAKE, "s", now)).isFalse();

        ApiCredential credential = ApiCredential.issue(UUID.randomUUID(), TENANT, "ERP", CLIENT_ID, FAKE.hash("s"),
                List.of(), null, null);
        credential.revoke(now, null);
        assertThat(credential.getStatus()).isEqualTo(ApiCredentialStatus.REVOKED);
        assertThat(credential.getRevokedAt()).isEqualTo(now);
        assertThat(credential.verify(FAKE, "s", now)).isFalse();
        assertThatThrownBy(() -> credential.rotate(FAKE.hash("otro"), now.plusSeconds(3600), null))
                .isInstanceOf(DomainException.class)
                .extracting(ex -> ((DomainException) ex).errorCode()).isEqualTo(ErrorCode.ILLEGAL_STATE_TRANSITION);
        assertThatThrownBy(() -> credential.revoke(now, null)).isInstanceOf(DomainException.class);
    }
}
