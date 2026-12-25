package com.nexsys.marketplace.shared.api;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

class CorrelationIdFilterTest {

    private final CorrelationIdFilter filter = new CorrelationIdFilter();

    @AfterEach
    void cleanMdc() {
        MDC.clear();
    }

    @Test
    void reutiliza_un_correlation_id_valido_del_cliente() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/tenants");
        request.addHeader(CorrelationId.HEADER, "corr-abc-123456");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertThat(response.getHeader(CorrelationId.HEADER)).isEqualTo("corr-abc-123456");
        assertThat(request.getAttribute(CorrelationId.MDC_KEY)).isEqualTo("corr-abc-123456");
        assertThat(MDC.get(CorrelationId.MDC_KEY)).isNull();
    }

    @Test
    void genera_uno_nuevo_si_el_cliente_manda_algo_inseguro() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/tenants");
        request.addHeader(CorrelationId.HEADER, "x\r\nInjected: 1");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        String assigned = response.getHeader(CorrelationId.HEADER);
        assertThat(assigned).isNotNull().isNotEqualTo("x\r\nInjected: 1");
        assertThat(assigned).matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    }

    @Test
    void limpia_el_mdc_aunque_el_resto_de_la_cadena_falle() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/tenants");
        MockHttpServletResponse response = new MockHttpServletResponse();

        try {
            filter.doFilter(request, response, (req, res) -> {
                throw new IllegalStateException("falla aguas abajo");
            });
        } catch (Exception ignored) {
            // esperado
        }

        assertThat(MDC.get(CorrelationId.MDC_KEY)).isNull();
    }
}
