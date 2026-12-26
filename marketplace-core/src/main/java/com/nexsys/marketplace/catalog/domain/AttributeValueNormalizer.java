package com.nexsys.marketplace.catalog.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.Locale;

/**
 * Normaliza el valor de un atributo de catalogo segun su {@link AttributeType} (WF-10): NUMBER queda como
 * decimal canonico sin ceros a la derecha ({@code 16.0 -> 16}), BOOLEAN como {@code true}/{@code false},
 * TEXT y ENUM en minusculas, sin acentos y con espacios colapsados. El resultado es lo que se guarda en
 * {@code sku_attribute_value.normalized_value} y lo que filtrara la busqueda de WF-11.
 */
public final class AttributeValueNormalizer {

    public static final int MAX_LENGTH = 200;

    private AttributeValueNormalizer() {
    }

    public static String normalize(AttributeType type, String rawValue) {
        if (type == null) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El atributo no tiene tipo");
        }
        if (rawValue == null || rawValue.isBlank()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El valor del atributo es obligatorio");
        }
        String raw = rawValue.trim();
        if (raw.length() > MAX_LENGTH) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED,
                    "El valor del atributo excede " + MAX_LENGTH + " caracteres");
        }
        return switch (type) {
            case NUMBER -> normalizeNumber(raw);
            case BOOLEAN -> normalizeBoolean(raw);
            case TEXT, ENUM -> normalizeText(raw);
        };
    }

    private static String normalizeNumber(String raw) {
        try {
            BigDecimal number = new BigDecimal(raw);
            if (number.stripTrailingZeros().scale() > 4) {
                throw new DomainException(ErrorCode.VALIDATION_FAILED,
                        "El valor numerico " + raw + " tiene mas de 4 decimales");
            }
            String normalized = number.stripTrailingZeros().toPlainString();
            if (normalized.length() > MAX_LENGTH) {
                throw new DomainException(ErrorCode.VALIDATION_FAILED, "El valor numerico excede " + MAX_LENGTH + " caracteres");
            }
            return normalized;
        } catch (NumberFormatException error) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED,
                    "El valor " + raw + " no es numerico para un atributo NUMBER");
        }
    }

    private static String normalizeBoolean(String raw) {
        String value = raw.toLowerCase(Locale.ROOT);
        if (!value.equals("true") && !value.equals("false")) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED,
                    "El valor " + raw + " no es booleano (true/false) para un atributo BOOLEAN");
        }
        return value;
    }

    private static String normalizeText(String raw) {
        String decomposed = Normalizer.normalize(raw, Normalizer.Form.NFD);
        String plain = decomposed.replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
        String collapsed = plain.replaceAll("\\s+", " ").trim();
        if (collapsed.isEmpty()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El valor del atributo queda vacio al normalizar");
        }
        if (collapsed.length() > MAX_LENGTH) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED,
                    "El valor normalizado excede " + MAX_LENGTH + " caracteres");
        }
        return collapsed;
    }
}
