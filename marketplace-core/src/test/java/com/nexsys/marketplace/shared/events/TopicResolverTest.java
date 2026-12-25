package com.nexsys.marketplace.shared.events;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class TopicResolverTest {

    private static final UUID TENANT = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID AGGREGATE = UUID.fromString("22222222-2222-2222-2222-222222222222");

    @Test
    void mapea_agregado_y_evento_al_topico_canonico() {
        assertThat(TopicResolver.topicFor("SalesOrder", "OrderPlaced"))
                .isEqualTo("nexsys.ordering.order-placed.v1");
        assertThat(TopicResolver.topicFor("SalesOrder", "OrderConfirmed"))
                .isEqualTo("nexsys.ordering.order-confirmed.v1");
        assertThat(TopicResolver.topicFor("SalesOrder", "InventoryReleased"))
                .isEqualTo("nexsys.ordering.inventory-released.v1");
        assertThat(TopicResolver.topicFor("Tenant", "TenantProvisioned"))
                .isEqualTo("nexsys.tenancy.tenant-provisioned.v1");
    }

    @Test
    void un_agregado_desconocido_usa_su_nombre_en_minusculas() {
        assertThat(TopicResolver.topicFor("CustomerCredit", "CreditHoldApplied"))
                .isEqualTo("nexsys.customercredit.credit-hold-applied.v1");
        assertThat(TopicResolver.deadLetterTopicFor("nexsys.ordering.order-confirmed.v1"))
                .isEqualTo("nexsys.ordering.order-confirmed.v1.dlq");
    }

    @Test
    void la_clave_de_particion_es_tenant_dos_puntos_agregado() {
        EventEnvelope business = envelope(TENANT);
        EventEnvelope platform = envelope(null);

        assertThat(business.partitionKey()).isEqualTo(TENANT + ":" + AGGREGATE);
        assertThat(platform.partitionKey()).isEqualTo("platform:" + AGGREGATE);
    }

    private static EventEnvelope envelope(UUID tenantId) {
        return new EventEnvelope(UUID.randomUUID(), tenantId, "SalesOrder", AGGREGATE, 1, "OrderConfirmed", 1,
                "corr-12345678", null, "{\"orderId\":\"" + AGGREGATE + "\"}", Instant.parse("2026-12-24T10:00:00Z"));
    }
}
