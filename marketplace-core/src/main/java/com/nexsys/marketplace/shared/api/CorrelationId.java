package com.nexsys.marketplace.shared.api;

import org.slf4j.MDC;

import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Identificador de correlacion por solicitud. Viaja en la cabecera {@value #HEADER}, en el MDC de logs
 * y en el campo {@code correlationId} de todo problema RFC 9457.
 */
public final class CorrelationId {

    public static final String HEADER = "X-Correlation-Id";
    public static final String MDC_KEY = "correlationId";

    /** Acepta UUID o identificadores simples de 8 a 64 caracteres; cualquier otra cosa se descarta. */
    private static final Pattern ACCEPTED = Pattern.compile("^[A-Za-z0-9._-]{8,64}$");

    private CorrelationId() {
    }

    /** Devuelve el id de la solicitud actual o genera uno si no hay filtro en el camino. */
    public static String current() {
        String value = MDC.get(MDC_KEY);
        return value == null || value.isBlank() ? UUID.randomUUID().toString() : value;
    }

    /** Normaliza el valor recibido del cliente; {@code null} si no es seguro reutilizarlo. */
    public static String sanitize(String candidate) {
        if (candidate == null) {
            return null;
        }
        String trimmed = candidate.trim();
        return ACCEPTED.matcher(trimmed).matches() ? trimmed : null;
    }
}
