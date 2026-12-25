package com.nexsys.marketplace.identity.api;

import com.nexsys.marketplace.support.AbstractH2Test;
import com.nexsys.marketplace.support.TestAuth;
import com.nexsys.marketplace.support.TestAuthConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * WF-13 sobre H2: limite de tasa por token/tenant y endpoint. Con capacidad 2 y reposicion de media
 * ficha por segundo, la tercera peticion seguida del mismo sujeto al mismo endpoint recibe
 * {@code 429 TOO_MANY_REQUESTS} con {@code Retry-After} y el contrato RFC 9457.
 */
@AutoConfigureMockMvc
@Import(TestAuthConfiguration.class)
@TestPropertySource(properties = {
        "nexsys.rate-limit.capacity=2",
        "nexsys.rate-limit.refill-per-second=0.5",
        "nexsys.rate-limit.enabled=true"
})
class RateLimitApiTest extends AbstractH2Test {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TestAuth testAuth;

    @Test
    void la_tercera_peticion_seguida_del_mismo_token_al_mismo_endpoint_es_429_con_retry_after() throws Exception {
        UUID tenant = UUID.randomUUID();
        TestAuth.Actor actor = testAuth.actorFor(tenant, "SALES");

        for (int i = 0; i < 2; i++) {
            mockMvc.perform(get("/api/v1/me").header("Authorization", actor.bearer()))
                    .andExpect(status().isOk());
        }

        mockMvc.perform(get("/api/v1/me").header("Authorization", actor.bearer()))
                .andExpect(status().isTooManyRequests())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(header().string("Retry-After", "2"))
                .andExpect(header().exists("X-Correlation-Id"))
                .andExpect(jsonPath("$.code").value("TOO_MANY_REQUESTS"))
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.retryAfter").value(2))
                .andExpect(jsonPath("$.correlationId").isNotEmpty());

        // Otro endpoint del mismo token tiene su propio cubo.
        mockMvc.perform(get("/api/v1/orders/{id}", UUID.randomUUID()).header("Authorization", actor.bearer()))
                .andExpect(status().isNotFound());

        // Otro sujeto del mismo tenant tambien tiene su propio cubo.
        TestAuth.Actor otro = testAuth.newActor(tenant, "SALES");
        mockMvc.perform(get("/api/v1/me").header("Authorization", otro.bearer()))
                .andExpect(status().isOk());
    }
}
