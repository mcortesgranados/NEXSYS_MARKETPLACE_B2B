package com.nexsys.marketplace.network.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * WF-07: reglas de credito del partner ({@link CreditProfile} y {@code Partner.canOrder}). Un partner con
 * riesgo BLOCKED no puede confirmar ordenes; el monto debe ir en la moneda del credito y no superar el
 * limite; un limite negativo es {@code 422 INVALID_CREDIT_LIMIT}; la direccion del partner es inmutable.
 */
class CreditProfileTest {

    private static final PartnerRiskStatus NORMAL = PartnerRiskStatus.NORMAL;

    private static Partner partner(String limit) {
        return Partner.create(UUID.randomUUID(), "res-300", "Reseller Trescientos", PartnerType.RESELLER, "GOLD",
                new BigDecimal(limit), "COP");
    }

    @Test
    void canOrder_exige_limite_suficiente_y_moneda_del_credito() {
        Partner partner = partner("1000000");

        assertThat(partner.canOrder(new BigDecimal("1000000"), "cop")).isTrue();
        assertThat(partner.canOrder(new BigDecimal("1000000.01"), "COP")).isFalse();
        assertThat(partner.canOrder(new BigDecimal("10"), "USD")).isFalse();
        assertThat(partner.canOrder(new BigDecimal("-1"), "COP")).isFalse();
        assertThat(partner.canOrder(null, "COP")).isFalse();
    }

    @Test
    void un_partner_bloqueado_o_con_riesgo_blocked_no_puede_confirmar() {
        Partner partner = partner("1000000");
        assertThat(partner.canOrder(new BigDecimal("10"), "COP")).isTrue();

        partner.block();

        assertThat(partner.getRiskStatus()).isEqualTo(PartnerRiskStatus.BLOCKED);
        assertThat(partner.canOrder(new BigDecimal("10"), "COP")).isFalse();
        assertThat(partner.creditProfile().riskStatus()).isEqualTo(PartnerRiskStatus.BLOCKED);

        // Riesgo BLOCKED sin bloqueo de estado: el perfil de credito ya lo impide.
        CreditProfile riskBlocked = new CreditProfile(new BigDecimal("100"), "COP", 30, PartnerRiskStatus.BLOCKED);
        assertThat(riskBlocked.canOrder(new BigDecimal("1"), "COP")).isFalse();
    }

    @Test
    void un_limite_negativo_es_422_invalid_credit_limit() {
        assertThatThrownBy(() -> partner("-1"))
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.INVALID_CREDIT_LIMIT);

        Partner partner = partner("500");
        assertThatThrownBy(() -> partner.changeCreditLimit(new BigDecimal("-0.01"), "COP"))
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.INVALID_CREDIT_LIMIT);

        partner.changeCreditLimit(new BigDecimal("2000000"), "usd");
        assertThat(partner.getCreditLimit()).isEqualByComparingTo("2000000");
        assertThat(partner.getCreditCurrency()).isEqualTo("USD");
        assertThat(partner.canOrder(new BigDecimal("2000000"), "USD")).isTrue();
    }

    @Test
    void la_direccion_del_partner_es_inmutable() {
        boolean hasMutator = Arrays.stream(PartnerAddress.class.getDeclaredMethods())
                .map(Method::getName)
                .anyMatch(name -> name.startsWith("set") || name.startsWith("change") || name.startsWith("update")
                        || name.startsWith("remove") || name.startsWith("delete"));
        assertThat(hasMutator).isFalse();

        PartnerAddress address = PartnerAddress.add(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                AddressType.FISCAL, "Calle 10 # 20-30", "Bogota", "Cundinamarca", "co", "110111");
        assertThat(address.getCountry()).isEqualTo("CO");
        assertThat(address.getType()).isEqualTo(AddressType.FISCAL);
        assertThat(PartnerRiskStatus.valueOf("NORMAL")).isEqualTo(NORMAL);
    }
}
