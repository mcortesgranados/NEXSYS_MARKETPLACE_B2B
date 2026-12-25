package com.nexsys.marketplace.shared.idempotency.app;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Huella canonica de la solicitud idempotente (05 §3.1): mismo cuerpo con otro formato u orden de
 * claves da la misma huella; otro cuerpo, otra ruta, otro metodo u otro tenant dan huella distinta.
 */
class RequestFingerprintTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private final UUID tenant = UUID.fromString("11111111-1111-1111-1111-111111111111");

    @Test
    void el_cuerpo_canonico_ordena_claves_y_quita_espacios() throws Exception {
        String body = "{ \"partnerId\" : \"p-1\", \"lines\" : [ { \"quantity\": 2, \"skuId\": \"s-1\" } ], \"currency\": \"COP\" }";

        String canonical = RequestFingerprint.canonicalBody(mapper, body.getBytes(StandardCharsets.UTF_8));

        assertThat(canonical).isEqualTo("{\"currency\":\"COP\",\"lines\":[{\"quantity\":2,\"skuId\":\"s-1\"}],\"partnerId\":\"p-1\"}");
        assertThat(canonical).doesNotContain(" ");
    }

    @Test
    void dos_cuerpos_equivalentes_con_distinto_formato_tienen_la_misma_huella() {
        String first = "{\"partnerId\":\"p-1\",\"currency\":\"COP\",\"lines\":[{\"skuId\":\"s-1\",\"quantity\":2}]}";
        String second = "{\n  \"lines\": [ { \"quantity\": 2, \"skuId\": \"s-1\" } ],\n  \"currency\": \"COP\",\n  \"partnerId\": \"p-1\"\n}";

        String hashFirst = RequestFingerprint.hash("POST", "/api/v1/orders", tenant,
                RequestFingerprint.canonicalBody(mapper, first.getBytes(StandardCharsets.UTF_8)));
        String hashSecond = RequestFingerprint.hash("POST", "/api/v1/orders", tenant,
                RequestFingerprint.canonicalBody(mapper, second.getBytes(StandardCharsets.UTF_8)));

        assertThat(hashFirst).isEqualTo(hashSecond).hasSize(64).matches("[0-9a-f]{64}");
    }

    @Test
    void un_cuerpo_distinto_o_otra_ruta_metodo_o_tenant_cambian_la_huella() {
        String canonical = RequestFingerprint.canonicalBody(mapper,
                "{\"partnerId\":\"p-1\",\"lines\":[{\"skuId\":\"s-1\",\"quantity\":2}]}".getBytes(StandardCharsets.UTF_8));
        String otherCanonical = RequestFingerprint.canonicalBody(mapper,
                "{\"partnerId\":\"p-1\",\"lines\":[{\"skuId\":\"s-1\",\"quantity\":3}]}".getBytes(StandardCharsets.UTF_8));
        String base = RequestFingerprint.hash("POST", "/api/v1/orders", tenant, canonical);

        assertThat(RequestFingerprint.hash("POST", "/api/v1/orders", tenant, otherCanonical)).isNotEqualTo(base);
        assertThat(RequestFingerprint.hash("POST", "/api/v1/other", tenant, canonical)).isNotEqualTo(base);
        assertThat(RequestFingerprint.hash("PUT", "/api/v1/orders", tenant, canonical)).isNotEqualTo(base);
        assertThat(RequestFingerprint.hash("POST", "/api/v1/orders", UUID.randomUUID(), canonical)).isNotEqualTo(base);
    }

    @Test
    void cuerpo_vacio_y_cuerpo_no_json_tienen_tratamiento_estable() {
        assertThat(RequestFingerprint.canonicalBody(mapper, new byte[0])).isEmpty();
        assertThat(RequestFingerprint.canonicalBody(mapper, null)).isEmpty();
        assertThat(RequestFingerprint.canonicalBody(mapper, "  texto plano  ".getBytes(StandardCharsets.UTF_8)))
                .isEqualTo("texto plano");
    }
}
