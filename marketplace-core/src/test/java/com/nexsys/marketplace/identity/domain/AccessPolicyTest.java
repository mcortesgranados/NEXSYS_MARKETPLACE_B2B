package com.nexsys.marketplace.identity.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** WF-13: validacion y ciclo de vida de {@code access_policy}. */
class AccessPolicyTest {

    private static final UUID TENANT = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID ACTOR = UUID.fromString("33333333-3333-3333-3333-333333333333");

    private static AccessPolicy policy(String subject, String resource, String action, PolicyEffect effect,
                                       Integer priority, Instant validFrom, Instant validTo) {
        return AccessPolicy.define(UUID.randomUUID(), TENANT, subject, resource, action,
                "{\"type\":\"tenantMatch\"}", effect, priority, "politica de prueba", validFrom, validTo, ACTOR);
    }

    @Test
    void el_sujeto_se_normaliza_a_las_cuatro_formas_documentadas() {
        assertThat(policy("*", "discount", "approve", PolicyEffect.ALLOW, null, null, null).getSubject()).isEqualTo("*");
        assertThat(policy(" role: sales_manager ", "discount", "approve", PolicyEffect.ALLOW, null, null, null).getSubject())
                .isEqualTo("role:SALES_MANAGER");
        assertThat(policy("user:" + ACTOR, "order", "confirm", PolicyEffect.ALLOW, null, null, null).getSubject())
                .isEqualTo("user:" + ACTOR);
        assertThat(policy("sub: idp-123 ", "order", "read", PolicyEffect.ALLOW, null, null, null).getSubject())
                .isEqualTo("sub:idp-123");

        assertThatThrownBy(() -> policy("SALES", "order", "read", PolicyEffect.ALLOW, null, null, null))
                .isInstanceOf(DomainException.class)
                .extracting(ex -> ((DomainException) ex).errorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED);
        assertThatThrownBy(() -> policy("user:no-es-uuid", "order", "read", PolicyEffect.ALLOW, null, null, null))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> policy(null, "order", "read", PolicyEffect.ALLOW, null, null, null))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void recurso_accion_y_prioridad_se_validan() {
        AccessPolicy created = policy("role:SALES", " Discount ", " Approve ", PolicyEffect.DENY, 500, null, null);
        assertThat(created.getResource()).isEqualTo("discount");
        assertThat(created.getAction()).isEqualTo("approve");
        assertThat(created.getPriority()).isEqualTo(500);
        assertThat(created.isEnabled()).isTrue();
        assertThat(created.getEffect()).isEqualTo(PolicyEffect.DENY);

        assertThatThrownBy(() -> policy("role:SALES", "Discount!", "approve", PolicyEffect.ALLOW, null, null, null))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> policy("role:SALES", "discount", "approve", PolicyEffect.ALLOW, 1001, null, null))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void una_politica_solo_es_efectiva_dentro_de_su_vigencia_y_mientras_esta_habilitada() {
        Instant now = Instant.parse("2026-12-25T12:00:00Z");
        Instant from = now.plusSeconds(60);
        Instant to = now.plusSeconds(120);

        assertThatThrownBy(() -> policy("role:SALES", "discount", "approve", PolicyEffect.ALLOW, null, to, from))
                .isInstanceOf(DomainException.class)
                .hasMessageContaining("validTo");

        AccessPolicy withWindow = policy("role:SALES", "discount", "approve", PolicyEffect.ALLOW, null, from, to);
        assertThat(withWindow.isEffectiveAt(now)).isFalse();
        assertThat(withWindow.isEffectiveAt(from)).isTrue();
        assertThat(withWindow.isEffectiveAt(to)).isFalse();

        withWindow.disable(ACTOR);
        assertThat(withWindow.isEnabled()).isFalse();
        assertThat(withWindow.isEffectiveAt(from)).isFalse();

        assertThat(policy("role:SALES", "order", "read", PolicyEffect.ALLOW, null, null, null).isEffectiveAt(now)).isTrue();
    }
}
