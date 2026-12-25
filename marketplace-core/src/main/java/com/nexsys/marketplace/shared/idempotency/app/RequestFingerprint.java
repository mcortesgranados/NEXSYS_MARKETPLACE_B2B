package com.nexsys.marketplace.shared.idempotency.app;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Huella de una solicitud idempotente (05 §3.1): SHA-256 de metodo + ruta + {@code tenant_id} + cuerpo
 * JSON normalizado (claves ordenadas, sin espacios). Dos cuerpos equivalentes con otro formato o
 * distinto orden de claves producen la misma huella; un cuerpo distinto produce otra.
 */
public final class RequestFingerprint {

    private RequestFingerprint() {
    }

    /**
     * Normaliza el cuerpo: si es JSON, ordena las claves de todos los objetos y lo vuelve a escribir sin
     * espacios; si esta vacio devuelve cadena vacia; si no es JSON devuelve el texto recortado (el
     * controlador lo rechazara despues con 400).
     */
    public static String canonicalBody(ObjectMapper mapper, byte[] body) {
        if (body == null || body.length == 0) {
            return "";
        }
        try {
            JsonNode tree = mapper.readTree(body);
            if (tree == null || tree.isMissingNode()) {
                return "";
            }
            return mapper.writeValueAsString(sorted(tree, mapper));
        } catch (IOException notJson) {
            return new String(body, StandardCharsets.UTF_8).trim();
        }
    }

    /** Huella SHA-256 en hexadecimal minuscula. */
    public static String hash(String method, String path, UUID tenantId, String canonicalBody) {
        String material = method.toUpperCase(Locale.ROOT) + "\n" + path + "\n" + tenantId + "\n" + canonicalBody;
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(material.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte value : digest) {
                hex.append(Character.forDigit((value >> 4) & 0xF, 16)).append(Character.forDigit(value & 0xF, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 no disponible en la JVM", impossible);
        }
    }

    private static JsonNode sorted(JsonNode node, ObjectMapper mapper) {
        if (node.isObject()) {
            ObjectNode sorted = mapper.createObjectNode();
            List<String> names = new ArrayList<>();
            node.fieldNames().forEachRemaining(names::add);
            Collections.sort(names);
            for (String name : names) {
                sorted.set(name, sorted(node.get(name), mapper));
            }
            return sorted;
        }
        if (node.isArray()) {
            ArrayNode array = mapper.createArrayNode();
            for (JsonNode child : node) {
                array.add(sorted(child, mapper));
            }
            return array;
        }
        return node;
    }
}
