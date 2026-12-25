package com.nexsys.marketplace.tenancy.api;

import com.nexsys.marketplace.shared.api.CorrelationId;
import com.nexsys.marketplace.support.AbstractH2Test;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
class TenantApiTest extends AbstractH2Test {

    @Autowired
    private MockMvc mockMvc;


    @Test
    void crea_un_tenant_y_devuelve_201() throws Exception {
        String code = "api-" + suffix();

        mockMvc.perform(post("/api/v1/tenants")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(code)))
                .andExpect(status().isCreated())
                .andExpect(header().exists(CorrelationId.HEADER))
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.code").value(code.toUpperCase()))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    void un_codigo_duplicado_es_409_del_catalogo_con_correlation_id() throws Exception {
        String code = "dup-" + suffix();
        mockMvc.perform(post("/api/v1/tenants").contentType(MediaType.APPLICATION_JSON).content(body(code)))
                .andExpect(status().isCreated());

        MvcResult result = mockMvc.perform(post("/api/v1/tenants")
                        .header(CorrelationId.HEADER, "corr-dup-000001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(code.toUpperCase())))
                .andExpect(status().isConflict())
                .andExpect(header().string(CorrelationId.HEADER, "corr-dup-000001"))
                .andExpect(jsonPath("$.code").value("CONFLICT"))
                .andExpect(jsonPath("$.correlationId").value("corr-dup-000001"))
                .andReturn();

        assertThat(result.getResponse().getContentType()).startsWith("application/problem+json");
    }

    @Test
    void un_tenant_inexistente_es_404_del_catalogo() throws Exception {
        mockMvc.perform(get("/api/v1/tenants/{id}", UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void un_id_con_formato_invalido_es_400() throws Exception {
        mockMvc.perform(get("/api/v1/tenants/{id}", "no-es-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void un_cuerpo_invalido_es_400_con_errors() throws Exception {
        mockMvc.perform(post("/api/v1/tenants")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"x\",\"name\":\"\",\"type\":\"RESELLER\",\"currency\":\"COP\",\"timezone\":\"America/Bogota\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors").isArray());
    }

    private static String suffix() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    private static String body(String code) {
        return """
                {"code":"%s","name":"Reseller de prueba","type":"RESELLER","currency":"COP","timezone":"America/Bogota"}
                """.formatted(code);
    }
}
