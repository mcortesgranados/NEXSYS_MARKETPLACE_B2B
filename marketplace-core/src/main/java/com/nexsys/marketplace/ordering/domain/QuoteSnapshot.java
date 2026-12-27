package com.nexsys.marketplace.ordering.domain;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;

/**
 * Serializacion canonica y SHA-256 del contenido de una version de cotizacion (WF-23): moneda, totales,
 * vigencia y lineas ordenadas por (skuId, termMonths, priceCalculationId). Reproducible desde la base:
 * con las mismas lineas y totales se obtiene el mismo hash.
 */
public final class QuoteSnapshot {

    private QuoteSnapshot() {
    }

    public static List<QuoteLine> canonicalLines(List<QuoteLine> lines) {
        return lines.stream()
                .sorted(Comparator.comparing(QuoteLine::getSkuId)
                        .thenComparing(line -> line.getTermMonths() == null ? 0 : line.getTermMonths())
                        .thenComparing(QuoteLine::getPriceCalculationId))
                .toList();
    }

    public static String hash(String currency, QuoteTotals totals, Instant validUntil, List<QuoteLine> lines) {
        StringBuilder canonical = new StringBuilder();
        canonical.append("v1|").append(currency).append('|')
                .append(totals.subtotal().stripTrailingZeros().toPlainString()).append('|')
                .append(totals.discountTotal().stripTrailingZeros().toPlainString()).append('|')
                .append(totals.taxTotal().stripTrailingZeros().toPlainString()).append('|')
                .append(totals.total().stripTrailingZeros().toPlainString()).append('|')
                .append(validUntil.toString());
        for (QuoteLine line : canonicalLines(lines)) {
            canonical.append('\n').append(line.getSkuId()).append('|')
                    .append(line.getTermMonths() == null ? "" : line.getTermMonths()).append('|')
                    .append(line.getPriceCalculationId()).append('|')
                    .append(line.getQuantity()).append('|')
                    .append(line.getUnitPrice().stripTrailingZeros().toPlainString()).append('|')
                    .append(line.getTotal().stripTrailingZeros().toPlainString());
        }
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(sha.digest(canonical.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException("SHA-256 no disponible", error);
        }
    }

    /** Subtotal con descuento de una linea: unitPrice x quantity - descuento (0 en WF-23). */
    public static BigDecimal net(BigDecimal unitPrice, int quantity) {
        return unitPrice.multiply(BigDecimal.valueOf(quantity));
    }
}
