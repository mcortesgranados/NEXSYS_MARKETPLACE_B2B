package com.nexsys.marketplace.billing.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InvoiceTest {

    private static final Instant NOW = Instant.parse("2026-12-28T12:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 28);

    @Test
    void emite_paga_parcial_y_credita_hasta_cerrar_el_saldo() {
        Invoice invoice = draft();
        invoice.issue("INV-2026-000001", NOW, TODAY.plusDays(30), BigDecimal.ONE, TODAY, "ORDER_CURRENCY");

        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.ISSUED);
        assertThat(invoice.getTotal()).isEqualByComparingTo("119.0000");
        assertThat(invoice.outstanding()).isEqualByComparingTo("119.0000");

        invoice.applyPayment("PAY-1", new BigDecimal("50"), NOW.plusSeconds(1));
        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.PARTIALLY_PAID);
        assertThat(invoice.outstanding()).isEqualByComparingTo("69.0000");

        invoice.addCreditNote("Ajuste comercial", new BigDecimal("69"), NOW.plusSeconds(2));
        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.CREDITED);
        assertThat(invoice.outstanding()).isEqualByComparingTo("0.0000");
    }

    @Test
    void rechaza_sobrepago_y_nota_credito_mayor_al_saldo() {
        Invoice invoice = draft();
        invoice.issue("INV-2026-000002", NOW, TODAY.plusDays(30), BigDecimal.ONE, TODAY, "ORDER_CURRENCY");

        assertThatThrownBy(() -> invoice.applyPayment("PAY-2", new BigDecimal("119.0001"), NOW))
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.OVERPAYMENT);
        assertThatThrownBy(() -> invoice.addCreditNote("Exceso", new BigDecimal("119.0001"), NOW))
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.CREDIT_NOTE_EXCEEDS_BALANCE);
    }

    @Test
    void marca_vencida_solo_si_tiene_saldo_y_la_fecha_paso() {
        Invoice invoice = draft();
        invoice.issue("INV-2026-000003", NOW, TODAY.minusDays(1), BigDecimal.ONE, TODAY.minusDays(31),
                "ORDER_CURRENCY");

        assertThat(invoice.markOverdue(TODAY, NOW.plusSeconds(3))).isTrue();
        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.OVERDUE);
        assertThat(invoice.markOverdue(TODAY, NOW.plusSeconds(4))).isFalse();
    }

    private Invoice draft() {
        UUID orderId = UUID.randomUUID();
        InvoiceLineDraft line = new InvoiceLineDraft(UUID.randomUUID(), "Laptop empresarial", 1,
                new BigDecimal("100.0000"), new BigDecimal("100.0000"), new BigDecimal("19.0000"),
                new BigDecimal("19.0000"), BigDecimal.ZERO.setScale(4), new BigDecimal("119.0000"));
        return Invoice.createDraft(UUID.randomUUID(), UUID.randomUUID(), InvoiceSourceType.ORDER, orderId,
                orderId, null, null, null, "COP", List.of(line), NOW);
    }
}
