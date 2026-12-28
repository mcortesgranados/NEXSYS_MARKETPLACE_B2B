package com.nexsys.marketplace.ordering.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * WF-27: libro de cupo en el dominio. Reservar descuenta disponible; reservar por encima es 409
 * CREDIT_LIMIT_EXCEEDED (P-17); liberar devuelve reservado; consumir pasa reservado a consumido; un pago
 * mayor que lo consumido es 422 OVERPAYMENT; el limite no puede quedar por debajo de lo usado.
 */
class CreditAccountTest {

    private static final Instant NOW = Instant.parse("2026-12-28T12:00:00Z");

    @Test
    void factura_que_supera_lo_reservado_exige_disponible_real() {
        CreditAccount account = CreditAccount.open(UUID.randomUUID(), UUID.randomUUID(), "COP",
                new BigDecimal("1000"), NOW);
        account.reserve(new BigDecimal("500"), NOW);
        account.reserve(new BigDecimal("300"), NOW);
        assertThat(account.available()).isEqualByComparingTo("200");

        // La factura de esta orden sube de 500 a 750: la diferencia de 250 no cabe en el disponible de 200.
        assertThatThrownBy(() -> account.settleInvoice(new BigDecimal("500"), new BigDecimal("750"), NOW))
                .isInstanceOf(DomainException.class)
                .satisfies(error -> assertThat(((DomainException) error).errorCode())
                        .isEqualTo(ErrorCode.CREDIT_LIMIT_EXCEEDED));
        assertThat(account.getReservedAmount()).isEqualByComparingTo("800");
        assertThat(account.getConsumedAmount()).isEqualByComparingTo("0");

        // Con 700 la diferencia de 200 cabe exacta: la reserva de esta orden se libera y el consumo sube.
        account.settleInvoice(new BigDecimal("500"), new BigDecimal("700"), NOW);
        assertThat(account.getReservedAmount()).isEqualByComparingTo("300");
        assertThat(account.getConsumedAmount()).isEqualByComparingTo("700");
        assertThat(account.available()).isEqualByComparingTo("0");
    }

    @Test
    void reservar_consumir_liberar_y_aplicar_pago_dejan_el_libro_cuadrado() {
        CreditAccount account = CreditAccount.open(UUID.randomUUID(), UUID.randomUUID(), "cop", new BigDecimal("1000"), NOW);
        assertThat(account.getCurrency()).isEqualTo("COP");
        assertThat(account.available()).isEqualByComparingTo("1000");

        account.reserve(new BigDecimal("600"), NOW);
        assertThat(account.getReservedAmount()).isEqualByComparingTo("600");
        assertThat(account.available()).isEqualByComparingTo("400");

        // Por encima del disponible: 409 CREDIT_LIMIT_EXCEEDED y el libro no se mueve.
        assertThatThrownBy(() -> account.reserve(new BigDecimal("400.0001"), NOW))
                .isInstanceOf(DomainException.class)
                .satisfies(error -> assertThat(((DomainException) error).errorCode())
                        .isEqualTo(ErrorCode.CREDIT_LIMIT_EXCEEDED));
        assertThat(account.getReservedAmount()).isEqualByComparingTo("600");

        // Cancelacion de una parte: vuelve el cupo.
        account.release(new BigDecimal("200"), NOW);
        assertThat(account.getReservedAmount()).isEqualByComparingTo("400");
        assertThat(account.available()).isEqualByComparingTo("600");

        // Factura: lo reservado pasa a consumido (el usado total no cambia).
        account.consume(new BigDecimal("400"), NOW);
        assertThat(account.getReservedAmount()).isEqualByComparingTo("0");
        assertThat(account.getConsumedAmount()).isEqualByComparingTo("400");
        assertThat(account.available()).isEqualByComparingTo("600");

        // Pago parcial y pago de mas.
        account.applyPayment(new BigDecimal("150"), NOW);
        assertThat(account.getConsumedAmount()).isEqualByComparingTo("250");
        assertThatThrownBy(() -> account.applyPayment(new BigDecimal("250.01"), NOW))
                .isInstanceOf(DomainException.class)
                .satisfies(error -> assertThat(((DomainException) error).errorCode())
                        .isEqualTo(ErrorCode.OVERPAYMENT));

        // Liberar mas de lo reservado: transicion ilegal. Consumir mas de lo reservado: idem.
        assertThatThrownBy(() -> account.release(new BigDecimal("1"), NOW))
                .isInstanceOf(DomainException.class)
                .satisfies(error -> assertThat(((DomainException) error).errorCode())
                        .isEqualTo(ErrorCode.ILLEGAL_STATE_TRANSITION));
        assertThatThrownBy(() -> account.consume(new BigDecimal("1"), NOW))
                .isInstanceOf(DomainException.class)
                .satisfies(error -> assertThat(((DomainException) error).errorCode())
                        .isEqualTo(ErrorCode.ILLEGAL_STATE_TRANSITION));

        // El limite no baja de lo consumido (250); subirlo funciona.
        assertThatThrownBy(() -> account.changeLimit(new BigDecimal("200"), NOW))
                .isInstanceOf(DomainException.class)
                .satisfies(error -> assertThat(((DomainException) error).errorCode())
                        .isEqualTo(ErrorCode.INVALID_CREDIT_LIMIT));
        account.changeLimit(new BigDecimal("2000"), NOW);
        assertThat(account.available()).isEqualByComparingTo("1750");

        // Montos negativos o cero no son movimientos validos.
        assertThatThrownBy(() -> account.reserve(BigDecimal.ZERO, NOW))
                .isInstanceOf(DomainException.class)
                .satisfies(error -> assertThat(((DomainException) error).errorCode())
                        .isEqualTo(ErrorCode.VALIDATION_FAILED));
        assertThatThrownBy(() -> account.reserve(new BigDecimal("-1"), NOW))
                .isInstanceOf(DomainException.class)
                .satisfies(error -> assertThat(((DomainException) error).errorCode())
                        .isEqualTo(ErrorCode.VALIDATION_FAILED));
    }
}
