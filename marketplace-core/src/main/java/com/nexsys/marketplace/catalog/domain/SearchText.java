package com.nexsys.marketplace.catalog.domain;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Texto normalizado para la busqueda del catalogo (WF-11): minusculas, sin acentos, solo {@code [a-z0-9]}
 * y espacios colapsados. {@link #compose(String, List)} arma el {@code product.search_text} que mantiene
 * {@link Product} (nombre del producto + nombres y atributos de sus SKU no archivados) y que la busqueda
 * consulta con {@code LIKE '%token%'} sobre el indice GIN trigram de {@code V7_2}. {@link #tokens(String)}
 * parte la consulta {@code q} en palabras ya normalizadas; una palabra vacia no produce token.
 */
public final class SearchText {

    public static final int MAX_LENGTH = 1000;

    private SearchText() {
    }

    /** Normaliza un texto libre: {@code "Portátil 16 GB"} -> {@code "portatil 16 gb"}; nulo o vacio -> {@code ""}. */
    public static String normalize(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String decomposed = Normalizer.normalize(raw, Normalizer.Form.NFD);
        String plain = decomposed.replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
        return plain.replaceAll("[^a-z0-9]+", " ").trim();
    }

    /** Palabras normalizadas de una consulta {@code q}; {@code null} o vacia -> lista vacia. */
    public static List<String> tokens(String q) {
        String normalized = normalize(q);
        if (normalized.isEmpty()) {
            return List.of();
        }
        return List.of(normalized.split("\\s+"));
    }

    /**
     * Compone el texto de busqueda: normaliza cada parte, las une con un espacio y recorta a
     * {@link #MAX_LENGTH}. Las partes nulas o vacias se omiten.
     */
    public static String compose(String name, List<String> parts) {
        List<String> normalized = new ArrayList<>();
        addNormalized(normalized, name);
        if (parts != null) {
            for (String part : parts) {
                addNormalized(normalized, part);
            }
        }
        String joined = String.join(" ", normalized).trim();
        return joined.length() <= MAX_LENGTH ? joined : joined.substring(0, MAX_LENGTH).trim();
    }

    private static void addNormalized(List<String> target, String raw) {
        String normalized = normalize(raw);
        if (!normalized.isEmpty()) {
            target.add(normalized);
        }
    }
}
