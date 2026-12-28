package com.nexsys.marketplace.shared.events;

import java.util.Locale;
import java.util.Map;

/**
 * Nombres canonicos de topicos Kafka del marketplace (WF-30): {@code nexsys.<contexto>.<evento>.v1}.
 *
 * <p>El contexto sale del agregado dueno del evento y el nombre del evento pasa de PascalCase a
 * kebab-case ({@code OrderConfirmed -> order-confirmed}). Los agregados desconocidos usan su propio
 * nombre en minusculas como contexto, para que el relay nunca invente un topico con caracteres
 * invalidos. El topico de DLQ de un evento es {@code <topico>.dlq}.</p>
 */
public final class TopicResolver {

    private static final String PREFIX = "nexsys.";
    private static final String VERSION_SUFFIX = ".v1";
    private static final String DLQ_SUFFIX = ".dlq";

    private static final Map<String, String> CONTEXT_BY_AGGREGATE = Map.of(
            "Tenant", "tenancy",
            "Partner", "network",
            "Product", "catalog",
            "Sku", "catalog",
            "PriceList", "pricing",
            "SalesOrder", "ordering",
            "Shipment", "logistics",
            "Rma", "logistics");

    private TopicResolver() {
    }

    public static String topicFor(EventEnvelope event) {
        return topicFor(event.aggregateType(), event.eventType());
    }

    public static String topicFor(String aggregateType, String eventType) {
        String context = CONTEXT_BY_AGGREGATE.getOrDefault(aggregateType, aggregateType.toLowerCase(Locale.ROOT));
        return PREFIX + context + "." + kebabCase(eventType) + VERSION_SUFFIX;
    }

    public static String deadLetterTopicFor(String topic) {
        return topic + DLQ_SUFFIX;
    }

    static String kebabCase(String value) {
        StringBuilder out = new StringBuilder(value.length() + 8);
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (Character.isUpperCase(c)) {
                if (i > 0 && (Character.isLowerCase(value.charAt(i - 1)) || Character.isDigit(value.charAt(i - 1)))) {
                    out.append('-');
                }
                out.append(Character.toLowerCase(c));
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }
}
