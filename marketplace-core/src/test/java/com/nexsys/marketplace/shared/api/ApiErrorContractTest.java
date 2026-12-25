package com.nexsys.marketplace.shared.api;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.support.AbstractH2Test;
import com.nexsys.marketplace.support.TestAuth;
import com.nexsys.marketplace.support.TestAuthConfiguration;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Contrato de errores (WF-02): todo fallo es un problema RFC 9457 con code, correlationId y los
 * campos de detalle que correspondan. El 409 usado es IDEMPOTENCY_IN_PROGRESS, uno de los dos codigos
 * con Retry-After (el otro es CONCURRENT_MODIFICATION, cubierto en las pruebas de ordenes).
 */
@AutoConfigureMockMvc
@Import({ApiErrorContractTest.FailingController.class, TestAuthConfiguration.class})
class ApiErrorContractTest extends AbstractH2Test {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TestAuth testAuth;

    @Test
    void un_409_devuelve_problem_json_con_code_correlationId_y_retry_after() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/_test/idempotency-in-progress")
                        .header("Authorization", testAuth.platformAdmin().bearer())
                        .header(CorrelationId.HEADER, "corr-test-0001"))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(header().string("Retry-After", "1"))
                .andExpect(header().string(CorrelationId.HEADER, "corr-test-0001"))
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_IN_PROGRESS"))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.title").value("Operacion en curso"))
                .andExpect(jsonPath("$.detail").value("La operacion sigue en curso"))
                .andExpect(jsonPath("$.instance").value("/api/v1/_test/idempotency-in-progress"))
                .andExpect(jsonPath("$.correlationId").value("corr-test-0001"))
                .andExpect(jsonPath("$.retryAfter").value(1))
                .andReturn();

        assertThat(result.getResponse().getContentType()).startsWith("application/problem+json");
    }

    @Test
    void un_412_no_lleva_retry_after() throws Exception {
        mockMvc.perform(get("/api/v1/_test/precondition").header("Authorization", testAuth.platformAdmin().bearer()))
                .andExpect(status().isPreconditionFailed())
                .andExpect(header().doesNotExist("Retry-After"))
                .andExpect(jsonPath("$.code").value("PRECONDITION_FAILED"))
                .andExpect(jsonPath("$.retryAfter").doesNotExist())
                .andExpect(jsonPath("$.correlationId").isNotEmpty());
    }

    @Test
    void una_validacion_invalida_devuelve_errors_con_el_campo() throws Exception {
        mockMvc.perform(post("/api/v1/_test/validation")
                        .header("Authorization", testAuth.platformAdmin().bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("name"))
                .andExpect(jsonPath("$.errors[0].message").isNotEmpty());
    }

    @Test
    void un_error_inesperado_es_500_sin_filtrar_el_mensaje_interno() throws Exception {
        mockMvc.perform(get("/api/v1/_test/boom").header("Authorization", testAuth.platformAdmin().bearer()))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.detail").value("Error interno"));
    }

    @Test
    void un_recurso_inexistente_es_404_del_catalogo() throws Exception {
        mockMvc.perform(get("/api/v1/_test/no-existe").header("Authorization", testAuth.platformAdmin().bearer()))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void un_metodo_no_soportado_es_405_del_catalogo() throws Exception {
        mockMvc.perform(delete("/api/v1/tenants").header("Authorization", testAuth.platformAdmin().bearer()))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
    }

    @Test
    void un_content_type_no_soportado_es_415_del_catalogo() throws Exception {
        mockMvc.perform(post("/api/v1/tenants")
                        .header("Authorization", testAuth.platformAdmin().bearer())
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("hola"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
    }

    @RestController
    static class FailingController {

        @GetMapping("/api/v1/_test/idempotency-in-progress")
        void idempotencyInProgress() {
            throw new DomainException(ErrorCode.IDEMPOTENCY_IN_PROGRESS, "La operacion sigue en curso");
        }

        @GetMapping("/api/v1/_test/precondition")
        void precondition() {
            throw new DomainException(ErrorCode.PRECONDITION_FAILED, "If-Match no coincide");
        }

        @GetMapping("/api/v1/_test/boom")
        void boom() {
            throw new IllegalStateException("detalle interno que no debe salir");
        }

        @PostMapping("/api/v1/_test/validation")
        void validation(@Valid @RequestBody SampleBody body) {
            // no-op: la validacion ocurre antes de entrar
        }
    }

    public record SampleBody(@NotBlank String name) {
    }
}
