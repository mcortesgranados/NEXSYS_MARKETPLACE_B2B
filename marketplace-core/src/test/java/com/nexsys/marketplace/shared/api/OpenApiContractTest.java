package com.nexsys.marketplace.shared.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexsys.marketplace.support.AbstractH2Test;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Contrato OpenAPI (WF-02): todo endpoint tiene operationId, tags y respuestas 2xx/4xx/5xx.
 * El JSON que sirve /v3/api-docs se exporta a docs/api/openapi.json en cada build.
 */
@AutoConfigureMockMvc
class OpenApiContractTest extends AbstractH2Test {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void el_contrato_cumple_la_regla_de_operacion_y_se_exporta() throws Exception {
        MvcResult result = mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn();

        String json = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode root = new ObjectMapper().readTree(json);
        JsonNode paths = root.path("paths");

        assertThat(paths.has("/api/v1/tenants")).as("path de tenants").isTrue();
        assertThat(paths.has("/api/v1/tenants/{id}")).as("path de tenant por id").isTrue();
        assertThat(paths.has("/api/v1/integrations/outbox/{id}/replay")).as("path de replay de outbox").isTrue();

        int operations = 0;
        for (Iterator<Map.Entry<String, JsonNode>> pathIt = paths.fields(); pathIt.hasNext(); ) {
            Map.Entry<String, JsonNode> path = pathIt.next();
            for (Iterator<Map.Entry<String, JsonNode>> methodIt = path.getValue().fields(); methodIt.hasNext(); ) {
                Map.Entry<String, JsonNode> method = methodIt.next();
                String where = method.getKey().toUpperCase() + " " + path.getKey();
                JsonNode operation = method.getValue();

                assertThat(operation.path("operationId").asText()).as("operationId de %s", where).isNotBlank();
                assertThat(operation.path("tags").size()).as("tags de %s", where).isGreaterThan(0);
                assertThat(hasStatus(operation.path("responses"), "2")).as("2xx de %s", where).isTrue();
                assertThat(hasStatus(operation.path("responses"), "4")).as("4xx de %s", where).isTrue();
                assertThat(hasStatus(operation.path("responses"), "5")).as("5xx de %s", where).isTrue();
                operations++;
            }
        }
        assertThat(operations).as("operaciones publicadas").isGreaterThanOrEqualTo(2);

        Path output = Path.of(System.getProperty("openapi.output", "../docs/api/openapi.json"))
                .toAbsolutePath().normalize();
        Files.createDirectories(output.getParent());
        String pretty = new ObjectMapper().writerWithDefaultPrettyPrinter().writeValueAsString(root);
        Files.writeString(output, pretty + System.lineSeparator(), StandardCharsets.UTF_8);
        assertThat(Files.readString(output, StandardCharsets.UTF_8)).contains("/api/v1/tenants");
    }

    private static boolean hasStatus(JsonNode responses, String prefix) {
        for (Iterator<String> it = responses.fieldNames(); it.hasNext(); ) {
            if (it.next().startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }
}
