package com.nexsys.marketplace.identity.app;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.nexsys.marketplace.identity.domain.PolicyCondition;
import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Traduce {@code access_policy.condition_json} al arbol de {@link PolicyCondition} y viceversa (WF-13).
 * El dominio no conoce Jackson: el JSON se valida y se convierte aqui. Formas aceptadas:
 *
 * <pre>
 * {"type":"roleIn","values":["SALES_MANAGER"]}
 * {"type":"in","left":"resource.territory","values":["CO","PE"]}
 * {"type":"attrEquals","left":"actor.partnerId","right":"resource.partnerId"}
 * {"type":"tenantMatch"}
 * {"type":"crossTenant","reason":"soporte"}
 * {"all":[ ... ]}   {"any":[ ... ]}
 * </pre>
 */
@Component
public class ConditionCodec {

    private static final int MAX_DEPTH = 4;
    private static final int MAX_CHILDREN = 16;
    private static final Set<String> PREFIXES = Set.of("actor.", "resource.", "tenant.");
    private static final int MAX_LITERAL = 64;

    private final ObjectMapper objectMapper;

    public ConditionCodec(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /** Parsea el JSON de una politica; {@code null} o blanco significa "sin condicion". */
    public PolicyCondition parse(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return parse(objectMapper.readTree(json), 0);
        } catch (JsonProcessingException malformed) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED,
                    "La condicion de la politica no es JSON valido");
        }
    }

    public PolicyCondition parse(JsonNode node) {
        return parse(node, 0);
    }

    /** Serializa la condicion a JSON; {@code null} se guarda como {@code null} (sin condicion). */
    public String toJson(PolicyCondition condition) {
        if (condition == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(toNode(condition));
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("No se pudo serializar la condicion de la politica", failure);
        }
    }

    /** Arbol JSON de una condicion guardada, para la respuesta HTTP; {@code null} si no hay condicion. */
    public JsonNode readTree(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readTree(json);
        } catch (JsonProcessingException malformed) {
            throw new IllegalStateException("Condition_json ilegible en la base: " + malformed.getOriginalMessage());
        }
    }

    private PolicyCondition parse(JsonNode node, int depth) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return null;
        }
        if (depth > MAX_DEPTH) {
            throw invalid("La condicion supera la profundidad maxima de " + MAX_DEPTH);
        }
        if (!node.isObject()) {
            throw invalid("La condicion debe ser un objeto JSON");
        }
        if (node.has("all") || node.has("any")) {
            String combinator = node.has("all") ? "all" : "any";
            JsonNode array = node.get(combinator);
            if (!array.isArray() || array.isEmpty() || array.size() > MAX_CHILDREN) {
                throw invalid("'" + combinator + "' debe ser una lista de 1 a " + MAX_CHILDREN + " condiciones");
            }
            List<PolicyCondition> children = new ArrayList<>();
            for (JsonNode child : array) {
                PolicyCondition parsed = parse(child, depth + 1);
                if (parsed == null) {
                    throw invalid("'" + combinator + "' no admite condiciones nulas");
                }
                children.add(parsed);
            }
            return "all".equals(combinator) ? PolicyCondition.all(children) : PolicyCondition.any(children);
        }
        String type = node.path("type").asText("").trim();
        if (type.isEmpty()) {
            throw invalid("La condicion debe declarar 'type', 'all' o 'any'");
        }
        return switch (type) {
            case "roleIn" -> PolicyCondition.roleIn(texts(node, "values", true));
            case "in" -> PolicyCondition.in(reference(node, "left"), texts(node, "values", true));
            case "attrEquals" -> PolicyCondition.attrEquals(reference(node, "left"), reference(node, "right"));
            case "tenantMatch" -> PolicyCondition.tenantMatch();
            case "crossTenant" -> PolicyCondition.crossTenant(text(node, "reason", true));
            default -> throw invalid("Tipo de condicion no soportado: " + type);
        };
    }

    private JsonNode toNode(PolicyCondition condition) {
        ObjectNode node = objectMapper.createObjectNode();
        switch (condition.kind()) {
            case ROLE_IN -> {
                node.put("type", "roleIn");
                array(node.putArray("values"), condition.values());
            }
            case IN -> {
                node.put("type", "in");
                node.put("left", condition.left());
                array(node.putArray("values"), condition.values());
            }
            case ATTR_EQUALS -> {
                node.put("type", "attrEquals");
                node.put("left", condition.left());
                node.put("right", condition.right());
            }
            case TENANT_MATCH -> node.put("type", "tenantMatch");
            case CROSS_TENANT -> {
                node.put("type", "crossTenant");
                node.put("reason", condition.right());
            }
            case ALL, ANY -> {
                ArrayNode children = node.putArray(condition.kind() == PolicyCondition.Kind.ALL ? "all" : "any");
                condition.children().forEach(child -> children.add(toNode(child)));
            }
        }
        return node;
    }

    private static void array(ArrayNode target, List<String> values) {
        values.forEach(target::add);
    }

    private String reference(JsonNode node, String field) {
        String value = text(node, field, true);
        if (value.startsWith("actor.") || value.startsWith("resource.") || value.startsWith("tenant.")) {
            if (value.length() <= field.length() + 1 || value.endsWith(".")) {
                throw invalid("La referencia '" + value + "' esta incompleta");
            }
            return value;
        }
        if (value.length() > MAX_LITERAL) {
            throw invalid("El literal de '" + field + "' supera " + MAX_LITERAL + " caracteres");
        }
        return value;
    }

    private static String text(JsonNode node, String field, boolean required) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            if (required) {
                throw invalid("Falta el campo '" + field + "' en la condicion");
            }
            return null;
        }
        if (!value.isTextual()) {
            throw invalid("El campo '" + field + "' debe ser texto");
        }
        String text = value.asText().trim();
        if (text.isEmpty()) {
            throw invalid("El campo '" + field + "' no puede estar vacio");
        }
        return text;
    }

    private static List<String> texts(JsonNode node, String field, boolean required) {
        JsonNode value = node.get(field);
        if (value == null || !value.isArray() || value.isEmpty()) {
            if (required) {
                throw invalid("El campo '" + field + "' debe ser una lista no vacia");
            }
            return List.of();
        }
        if (value.size() > MAX_CHILDREN) {
            throw invalid("El campo '" + field + "' admite hasta " + MAX_CHILDREN + " valores");
        }
        List<String> values = new ArrayList<>();
        for (JsonNode item : value) {
            if (!item.isTextual() || item.asText().isBlank()) {
                throw invalid("El campo '" + field + "' solo admite textos no vacios");
            }
            values.add(item.asText().trim().toUpperCase(Locale.ROOT));
        }
        return values;
    }

    private static DomainException invalid(String detail) {
        return new DomainException(ErrorCode.VALIDATION_FAILED, detail);
    }
}
