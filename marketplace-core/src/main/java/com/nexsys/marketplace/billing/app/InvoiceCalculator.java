package com.nexsys.marketplace.billing.app;

import com.nexsys.marketplace.billing.domain.InvoiceLineDraft;
import com.nexsys.marketplace.billing.domain.InvoiceOrderPort;
import com.nexsys.marketplace.billing.domain.InvoiceTaxPort;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Calcula la factura de una orden con la fachada de impuesto y redondeo HALF_UP. El impuesto se
 * recalcula con la tasa vigente al emitir; no se confia en el {@code tax_amount} que trae la orden.
 */
@Component
public class InvoiceCalculator {

    private static final int SCALE = 4;

    private final InvoiceTaxPort taxPort;
    private final InvoiceTaxSource taxSource;

    public InvoiceCalculator(InvoiceTaxPort taxPort, InvoiceTaxSource taxSource) {
        this.taxPort = taxPort;
        this.taxSource = taxSource;
    }

    public CalculatedInvoice calculate(InvoiceOrderPort.OrderView order, LocalDate issueDate) {
        if (order.lines() == null || order.lines().isEmpty()) {
            throw new IllegalArgumentException("La orden no tiene lineas");
        }
        String country = taxSource.country(order.tenantId(), order.endCustomerId());
        List<LineCalculation> calculations = new ArrayList<>();
        List<BigDecimal> rawTotals = new ArrayList<>();
        int minorUnits = 2;

        for (InvoiceOrderPort.OrderLineView line : order.lines()) {
            String category = taxSource.taxCategory(order.tenantId(), line.skuId());
            BigDecimal net = line.grossAmount().subtract(line.discountAmount()).setScale(SCALE, RoundingMode.HALF_UP);
            InvoiceTaxPort.TaxResult tax = taxPort.tax(net, order.currency(), country, category, issueDate);
            minorUnits = tax.minorUnits();
            BigDecimal rate = tax.rate().setScale(4, RoundingMode.HALF_UP);
            BigDecimal taxAmount = tax.taxAmount().setScale(SCALE, RoundingMode.HALF_UP);
            BigDecimal rawTotal = net.add(taxAmount).setScale(SCALE, RoundingMode.HALF_UP);
            calculations.add(new LineCalculation(line, net, rate, taxAmount, rawTotal));
            rawTotals.add(rawTotal);
        }

        Rounded rounded = roundLines(rawTotals, minorUnits);
        List<InvoiceLineDraft> drafts = new ArrayList<>(calculations.size());
        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal taxTotal = BigDecimal.ZERO;

        for (int index = 0; index < calculations.size(); index++) {
            LineCalculation calc = calculations.get(index);
            BigDecimal roundedTotal = rounded.lines().get(index);
            BigDecimal adjustment = roundedTotal.subtract(calc.rawTotal()).setScale(SCALE, RoundingMode.HALF_UP);
            BigDecimal unitPrice = calc.net().divide(BigDecimal.valueOf(calc.line().quantity()), SCALE,
                    RoundingMode.HALF_UP);
            drafts.add(new InvoiceLineDraft(
                    calc.line().id(),
                    taxSource.skuName(order.tenantId(), calc.line().skuId()),
                    calc.line().quantity(),
                    unitPrice,
                    calc.net(),
                    calc.rate(),
                    calc.taxAmount(),
                    adjustment,
                    roundedTotal
            ));
            subtotal = subtotal.add(calc.net());
            taxTotal = taxTotal.add(calc.taxAmount());
        }

        BigDecimal total = rounded.total();
        BigDecimal roundingTotal = total.subtract(subtotal).subtract(taxTotal).setScale(SCALE, RoundingMode.HALF_UP);
        return new CalculatedInvoice(List.copyOf(drafts), subtotal.setScale(SCALE, RoundingMode.HALF_UP),
                taxTotal.setScale(SCALE, RoundingMode.HALF_UP), roundingTotal, total, minorUnits);
    }

    /**
     * Redondea cada linea a la unidad menor, calcula el total directo y asigna el residuo a la linea de
     * mayor importe. La suma de lineas siempre es igual al total.
     */
    private static Rounded roundLines(List<BigDecimal> rawLines, int minorUnits) {
        BigDecimal rawSum = BigDecimal.ZERO;
        int largestIndex = 0;
        BigDecimal largest = new BigDecimal("-1");
        List<BigDecimal> rounded = new ArrayList<>(rawLines.size());
        for (int index = 0; index < rawLines.size(); index++) {
            BigDecimal raw = rawLines.get(index).setScale(SCALE, RoundingMode.HALF_UP);
            rawSum = rawSum.add(raw);
            if (raw.compareTo(largest) > 0) {
                largest = raw;
                largestIndex = index;
            }
            rounded.add(raw.setScale(minorUnits, RoundingMode.HALF_UP).setScale(SCALE, RoundingMode.HALF_UP));
        }
        BigDecimal total = rawSum.setScale(minorUnits, RoundingMode.HALF_UP).setScale(SCALE, RoundingMode.HALF_UP);
        BigDecimal roundedSum = rounded.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal adjustment = total.subtract(roundedSum);
        if (adjustment.signum() != 0) {
            rounded.set(largestIndex, rounded.get(largestIndex).add(adjustment).setScale(SCALE, RoundingMode.HALF_UP));
        }
        return new Rounded(List.copyOf(rounded), total);
    }

    private record LineCalculation(InvoiceOrderPort.OrderLineView line, BigDecimal net, BigDecimal rate,
                                   BigDecimal taxAmount, BigDecimal rawTotal) {
    }

    private record Rounded(List<BigDecimal> lines, BigDecimal total) {
    }
}
