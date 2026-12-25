package com.nexsys.marketplace.audit.domain;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** WF-14: formula de encadenado de la auditoria (05 §7.3). */
class AuditHashTest {

    private static final UUID TENANT = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID ACTOR = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID RESOURCE = UUID.fromString("33333333-3333-3333-3333-333333333333");
    private static final Instant AT = Instant.parse("2026-12-25T15:30:00.123456Z");

    private static String hash(String previous, UUID actor, String action, String resourceType, UUID resourceId,
                               String beforeHash, String afterHash, String correlationId) {
        return AuditHash.chain(previous, TENANT, AT, actor, action, resourceType, resourceId,
                beforeHash, afterHash, correlationId);
    }

    @Test
    void es_determinista_y_sensible_a_cada_campo() {
        String base = hash("a".repeat(64), ACTOR, "OrderConfirmed", "SalesOrder", RESOURCE,
                "b".repeat(64), "c".repeat(64), "corr-0001");
        assertThat(base).hasSize(64).matches("[0-9a-f]{64}");
        assertThat(hash("a".repeat(64), ACTOR, "OrderConfirmed", "SalesOrder", RESOURCE,
                "b".repeat(64), "c".repeat(64), "corr-0001")).isEqualTo(base);

        assertThat(hash(null, ACTOR, "OrderConfirmed", "SalesOrder", RESOURCE,
                "b".repeat(64), "c".repeat(64), "corr-0001")).isNotEqualTo(base);
        assertThat(hash("a".repeat(64), null, "OrderConfirmed", "SalesOrder", RESOURCE,
                "b".repeat(64), "c".repeat(64), "corr-0001")).isNotEqualTo(base);
        assertThat(hash("a".repeat(64), ACTOR, "OrderCancelled", "SalesOrder", RESOURCE,
                "b".repeat(64), "c".repeat(64), "corr-0001")).isNotEqualTo(base);
        assertThat(hash("a".repeat(64), ACTOR, "OrderConfirmed", "SalesOrder", null,
                "b".repeat(64), "c".repeat(64), "corr-0001")).isNotEqualTo(base);
        assertThat(hash("a".repeat(64), ACTOR, "OrderConfirmed", "SalesOrder", RESOURCE,
                null, "c".repeat(64), "corr-0001")).isNotEqualTo(base);
        assertThat(hash("a".repeat(64), ACTOR, "OrderConfirmed", "SalesOrder", RESOURCE,
                "b".repeat(64), "c".repeat(64), "corr-0002")).isNotEqualTo(base);
    }

    @Test
    void occurred_at_se_trunca_a_microsegundos_para_que_el_recalculo_tras_la_base_coincida() {
        Instant withNanos = Instant.parse("2026-12-25T15:30:00.123456789Z");
        String truncated = AuditHash.chain(null, TENANT, withNanos.truncatedTo(java.time.temporal.ChronoUnit.MICROS),
                ACTOR, "OrderConfirmed", "SalesOrder", RESOURCE, null, null, "corr-1");
        String withNanosHash = AuditHash.chain(null, TENANT, withNanos, ACTOR, "OrderConfirmed", "SalesOrder",
                RESOURCE, null, null, "corr-1");

        assertThat(withNanosHash).isEqualTo(truncated);
    }

    @Test
    void sha256_hex_de_texto_conocido() {
        assertThat(AuditHash.sha256Hex("")).isEqualTo("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855");
        assertThat(AuditHash.sha256Hex("abc")).isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }

    @Test
    void la_cabeza_vacia_arranca_en_cero_y_solo_avanza() {
        AuditChainHead head = AuditChainHead.start(TENANT);
        assertThat(head.getLastSequence()).isZero();
        assertThat(head.getLastHash()).isNull();

        head.advance(1, "h1");
        head.advance(2, "h2");
        assertThat(head.getLastSequence()).isEqualTo(2);
        assertThat(head.getLastHash()).isEqualTo("h2");

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> head.advance(2, "otro"))
                .isInstanceOf(IllegalStateException.class);
    }
}
