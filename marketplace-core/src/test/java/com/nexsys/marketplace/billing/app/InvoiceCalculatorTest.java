package com.nexsys.marketplace.billing.app;

import com.nexsys.marketplace.billing.domain.InvoiceOrderPort;
import com.nexsys.marketplace.billing.domain.InvoiceTaxPort;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class InvoiceCalculatorTest {

    @Test
    void tres_lineas_con_fracciones_cuadran_y_dejan_el_residuo_en_la_linea_mayor() {
        InvoiceTaxPort taxPort = mock(InvoiceTaxPort.class);
        InvoiceTaxSource taxSource = mock(InvoiceTaxSource.class);
        when(taxSource.country(any(), any())).thenReturn("CO");
        when(taxSource.taxCategory(any(), any())).thenReturn("STANDARD");
        when(taxSource.skuName(any(), any())).thenReturn("Laptop");
        when(taxPort.tax(any(), any(), any(), any(), any()))
                .thenReturn(new InvoiceTaxPort.TaxResult(new BigDecimal("19.0000"),
                        BigDecimal.ZERO.setScale(4), 2));

        UUID tenant = UUID.randomUUID();
        InvoiceOrderPort.OrderView order = new InvoiceOrderPort.OrderView(
                UUID.randomUUID(), tenant, UUID.randomUUID(), null, "COP", new BigDecimal("0.0150"), "FULFILLED",
                List.of(
                        new InvoiceOrderPort.OrderLineView(UUID.randomUUID(), UUID.randomUUID(), 1,
                                new BigDecimal("0.0050"), BigDecimal.ZERO),
                        new InvoiceOrderPort.OrderLineView(UUID.randomUUID(), UUID.randomUUID(), 1,
                                new BigDecimal("0.0050"), BigDecimal.ZERO),
                        new InvoiceOrderPort.OrderLineView(UUID.randomUUID(), UUID.randomUUID(), 1,
                                new BigDecimal("0.0050"), BigDecimal.ZERO)));

        CalculatedInvoice result = new InvoiceCalculator(taxPort, taxSource)
                .calculate(order, LocalDate.of(2026, 12, 28));

        assertThat(result.total()).isEqualByComparingTo("0.0200");
        assertThat(result.subtotal()).isEqualByComparingTo("0.0150");
        assertThat(result.taxTotal()).isEqualByComparingTo("0.0000");
        assertThat(result.roundingTotal()).isEqualByComparingTo("0.0050");
        assertThat(result.lines()).extracting(line -> line.total().stripTrailingZeros().toPlainString())
                .containsExactly("0", "0.01", "0.01");
        BigDecimal sum = result.lines().stream().map(line -> line.total()).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(sum).isEqualByComparingTo(result.total());
    }
}
