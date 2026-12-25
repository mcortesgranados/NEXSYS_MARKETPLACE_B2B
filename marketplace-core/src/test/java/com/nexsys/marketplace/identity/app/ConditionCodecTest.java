package com.nexsys.marketplace.identity.app;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexsys.marketplace.identity.domain.PolicyCondition;
import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** WF-13: el JSON de {@code access_policy.condition_json} se valida y se convierte al arbol del dominio. */
class ConditionCodecTest {

    private final ConditionCodec codec = new ConditionCodec(new ObjectMapper());
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void convierte_los_cinco_tipos_y_los_combinadores() throws Exception {
        PolicyCondition attrEquals = codec.parse("{\"type\":\"attrEquals\",\"left\":\"actor.partnerId\",\"right\":\"resource.partnerId\"}");
        assertThat(attrEquals.kind()).isEqualTo(PolicyCondition.Kind.ATTR_EQUALS);
        assertThat(attrEquals.left()).isEqualTo("actor.partnerId");
        assertThat(attrEquals.right()).isEqualTo("resource.partnerId");

        PolicyCondition territory = codec.parse("{\"type\":\"in\",\"left\":\"resource.territory\",\"values\":[\"co\",\"pe\"]}");
        assertThat(territory.kind()).isEqualTo(PolicyCondition.Kind.IN);
        assertThat(territory.values()).containsExactly("CO", "PE");

        PolicyCondition roles = codec.parse("{\"type\":\"roleIn\",\"values\":[\"sales_manager\"]}");
        assertThat(roles.kind()).isEqualTo(PolicyCondition.Kind.ROLE_IN);
        assertThat(roles.values()).containsExactly("SALES_MANAGER");

        assertThat(codec.parse("{\"type\":\"tenantMatch\"}").kind()).isEqualTo(PolicyCondition.Kind.TENANT_MATCH);
        assertThat(codec.parse("{\"type\":\"crossTenant\",\"reason\":\"soporte\"}").right()).isEqualTo("soporte");

        PolicyCondition compuesta = codec.parse("""
                {"all":[{"type":"tenantMatch"},{"any":[{"type":"roleIn","values":["ADMIN"]},{"type":"in","left":"resource.territory","values":["CO"]}]}]}
                """);
        assertThat(compuesta.kind()).isEqualTo(PolicyCondition.Kind.ALL);
        assertThat(compuesta.children()).hasSize(2);
        assertThat(compuesta.containsCrossTenant()).isFalse();
        assertThat(codec.parse("{\"type\":\"crossTenant\",\"reason\":\"soporte\"}").containsCrossTenant()).isTrue();
    }

    @Test
    void sin_condicion_el_json_nulo_es_valido_y_el_roundtrip_es_estable() throws Exception {
        assertThat(codec.parse((String) null)).isNull();
        assertThat(codec.parse("   ")).isNull();
        assertThat(codec.parse(json.readTree("null"))).isNull();
        assertThat(codec.toJson(null)).isNull();

        String original = "{\"all\":[{\"type\":\"roleIn\",\"values\":[\"SALES\"]},"
                + "{\"type\":\"attrEquals\",\"left\":\"actor.partnerId\",\"right\":\"resource.partnerId\"}]}";
        PolicyCondition parsed = codec.parse(original);
        String reserialized = codec.toJson(parsed);

        PolicyCondition again = codec.parse(reserialized);
        assertThat(again).isEqualTo(parsed);
        assertThat(codec.readTree(reserialized).get("all")).hasSize(2);
    }

    @Test
    void rechaza_tipos_desconocidos_valores_vacios_y_referencias_incompletas() {
        assertInvalid("[{\"type\":\"tenantMatch\"}]", "objeto JSON");
        assertInvalid("{\"type\":\"siempre\"}", "no soportado");
        assertInvalid("{\"type\":\"roleIn\",\"values\":[]}", "lista no vacia");
        assertInvalid("{\"type\":\"in\",\"left\":\"resource.territory\"}", "lista no vacia");
        assertInvalid("{\"type\":\"attrEquals\",\"left\":\"actor.partnerId\"}", "Falta el campo 'right'");
        assertInvalid("{\"type\":\"attrEquals\",\"left\":\"actor.\",\"right\":\"resource.x\"}", "incompleta");
        assertInvalid("{\"type\":\"crossTenant\"}", "Falta el campo 'reason'");
        assertInvalid("{\"all\":[null]}", "condiciones nulas");
        assertInvalid("{\"type\":\"tenantMatch\"", "JSON valido");
    }

    private void assertInvalid(String condition, String messagePart) {
        assertThatThrownBy(() -> codec.parse(condition))
                .isInstanceOf(DomainException.class)
                .hasMessageContaining(messagePart)
                .extracting(ex -> ((DomainException) ex).errorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED);
    }
}
