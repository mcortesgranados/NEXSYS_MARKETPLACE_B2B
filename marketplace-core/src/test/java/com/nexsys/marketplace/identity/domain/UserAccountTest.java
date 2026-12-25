package com.nexsys.marketplace.identity.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UserAccountTest {

    private static final UUID TENANT = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID ACTOR = UUID.fromString("22222222-2222-2222-2222-222222222222");

    @Test
    void invitar_normaliza_correo_y_nombre_y_deja_la_cuenta_invited_con_token_version_1() {
        UserAccount user = UserAccount.invite(UUID.randomUUID(), TENANT, "  Ana.Perez@Example.COM ", "  Ana Perez  ", ACTOR);

        assertThat(user.getEmail()).isEqualTo("ana.perez@example.com");
        assertThat(user.getDisplayName()).isEqualTo("Ana Perez");
        assertThat(user.getStatus()).isEqualTo(UserStatus.INVITED);
        assertThat(user.getTokenVersion()).isEqualTo(1);
        assertThat(user.getIdpSubject()).isNull();
    }

    @Test
    void invitar_rechaza_correo_invalido_y_nombre_vacio() {
        assertThatThrownBy(() -> UserAccount.invite(UUID.randomUUID(), TENANT, "sin-arroba", "Ana", ACTOR))
                .isInstanceOf(DomainException.class)
                .extracting(ex -> ((DomainException) ex).errorCode())
                .isEqualTo(ErrorCode.VALIDATION_FAILED);
        assertThatThrownBy(() -> UserAccount.invite(UUID.randomUUID(), TENANT, "ana@example.com", "  ", ACTOR))
                .isInstanceOf(DomainException.class)
                .extracting(ex -> ((DomainException) ex).errorCode())
                .isEqualTo(ErrorCode.VALIDATION_FAILED);
        assertThatThrownBy(() -> UserAccount.invite(UUID.randomUUID(), TENANT, "ana@example.com", "x".repeat(161), ACTOR))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void vincular_el_sujeto_del_idp_activa_la_cuenta_y_no_permite_otro_sujeto() {
        UserAccount user = UserAccount.invite(UUID.randomUUID(), TENANT, "ana@example.com", "Ana", ACTOR);

        user.bindIdpSubject("idp-ana");
        assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(user.getIdpSubject()).isEqualTo("idp-ana");

        // Volver a vincular el mismo sujeto es idempotente; otro sujeto es conflicto.
        user.bindIdpSubject("idp-ana");
        assertThatThrownBy(() -> user.bindIdpSubject("idp-otro"))
                .isInstanceOf(DomainException.class)
                .extracting(ex -> ((DomainException) ex).errorCode())
                .isEqualTo(ErrorCode.CONFLICT);
        assertThatThrownBy(() -> user.bindIdpSubject("  "))
                .isInstanceOf(DomainException.class)
                .extracting(ex -> ((DomainException) ex).errorCode())
                .isEqualTo(ErrorCode.VALIDATION_FAILED);
    }

    @Test
    void suspender_y_reactivar_respetan_las_transiciones() {
        UserAccount user = UserAccount.invite(UUID.randomUUID(), TENANT, "ana@example.com", "Ana", ACTOR);
        user.bindIdpSubject("idp-ana");

        user.suspend(ACTOR);
        assertThat(user.getStatus()).isEqualTo(UserStatus.SUSPENDED);
        assertThatThrownBy(() -> user.suspend(ACTOR)).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> user.bindIdpSubject("idp-ana")).isInstanceOf(DomainException.class);

        user.reactivate(ACTOR);
        assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThatThrownBy(() -> user.reactivate(ACTOR)).isInstanceOf(DomainException.class);
    }

    @Test
    void un_usuario_sin_identidad_vinculada_no_se_reactiva() {
        UserAccount user = UserAccount.invite(UUID.randomUUID(), TENANT, "ana@example.com", "Ana", ACTOR);
        user.suspend(ACTOR);

        assertThatThrownBy(() -> user.reactivate(ACTOR))
                .isInstanceOf(DomainException.class)
                .extracting(ex -> ((DomainException) ex).errorCode())
                .isEqualTo(ErrorCode.ILLEGAL_STATE_TRANSITION);
    }

    @Test
    void revocar_sesiones_incrementa_token_version() {
        UserAccount user = UserAccount.invite(UUID.randomUUID(), TENANT, "ana@example.com", "Ana", ACTOR);
        user.bindIdpSubject("idp-ana");

        assertThat(user.revokeSessions(ACTOR)).isEqualTo(2);
        assertThat(user.revokeSessions(ACTOR)).isEqualTo(3);
        assertThat(user.getTokenVersion()).isEqualTo(3);
    }

    @Test
    void solo_un_usuario_activo_registra_ultimo_acceso() {
        UserAccount user = UserAccount.invite(UUID.randomUUID(), TENANT, "ana@example.com", "Ana", ACTOR);
        assertThatThrownBy(() -> user.markLogin(Instant.now(), ACTOR)).isInstanceOf(DomainException.class);

        user.bindIdpSubject("idp-ana");
        Instant at = Instant.parse("2026-12-25T12:00:00Z");
        user.markLogin(at, ACTOR);
        assertThat(user.getLastLoginAt()).isEqualTo(at);
    }
}
