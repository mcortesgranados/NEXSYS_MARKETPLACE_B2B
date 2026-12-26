package com.nexsys.marketplace.pricing.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.UUID;

/**
 * Hash de las entradas de un calculo de precio (WF-15, P-06): SHA-256 en hexadecimal minusculas de la
 * representacion canonica y separada por {@code |} de tenant, partner, SKU, cantidad, termino, fecha de
 * calculo ({@code asOf}), lista, version de la lista, moneda y huella de reglas. Mismos insumos con la
 * misma version y la misma fecha producen el mismo hash; cambiar cantidad, termino, fecha o version
 * produce otro.
 */
public final class InputsHash {

    private InputsHash() {
    }

    public static String compute(UUID tenantId, UUID partnerId, UUID skuId, int quantity, Integer termMonths,
                                 LocalDate asOf, UUID priceListId, long priceListVersion, String currency,
                                 String rulesFingerprint) {
        String canonical = String.join("|",
                "v1",
                String.valueOf(tenantId),
                String.valueOf(partnerId),
                String.valueOf(skuId),
                String.valueOf(quantity),
                termMonths == null ? "" : String.valueOf(termMonths),
                String.valueOf(asOf),
                String.valueOf(priceListId),
                String.valueOf(priceListVersion),
                currency == null ? "" : currency,
                rulesFingerprint == null ? "" : rulesFingerprint);
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException("SHA-256 no disponible", error);
        }
    }
}
