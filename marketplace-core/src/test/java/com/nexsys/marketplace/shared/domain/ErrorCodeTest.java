package com.nexsys.marketplace.shared.domain;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class ErrorCodeTest {

    @Test
    void cada_codigo_tiene_estado_http_titulo_y_nombre_unico() {
        Set<String> codes = Arrays.stream(ErrorCode.values()).map(ErrorCode::code).collect(Collectors.toSet());
        assertThat(codes).hasSize(ErrorCode.values().length);

        for (ErrorCode errorCode : ErrorCode.values()) {
            assertThat(errorCode.httpStatus()).as(errorCode.name()).isBetween(400, 599);
            assertThat(errorCode.title()).as(errorCode.name()).isNotBlank();
            assertThat(errorCode.code()).isEqualTo(errorCode.name());
        }
    }

    @Test
    void los_estados_del_catalogo_semilla_son_los_pactados() {
        assertThat(ErrorCode.VALIDATION_FAILED.httpStatus()).isEqualTo(400);
        assertThat(ErrorCode.FORBIDDEN.httpStatus()).isEqualTo(403);
        assertThat(ErrorCode.NOT_FOUND.httpStatus()).isEqualTo(404);
        assertThat(ErrorCode.CONFLICT.httpStatus()).isEqualTo(409);
        assertThat(ErrorCode.ILLEGAL_STATE_TRANSITION.httpStatus()).isEqualTo(409);
        assertThat(ErrorCode.CONCURRENT_MODIFICATION.httpStatus()).isEqualTo(409);
        assertThat(ErrorCode.INSUFFICIENT_ATP.httpStatus()).isEqualTo(409);
        assertThat(ErrorCode.CREDIT_LIMIT_EXCEEDED.httpStatus()).isEqualTo(409);
        assertThat(ErrorCode.IDEMPOTENCY_IN_PROGRESS.httpStatus()).isEqualTo(409);
        assertThat(ErrorCode.IDEMPOTENCY_KEY_REUSED.httpStatus()).isEqualTo(422);
        assertThat(ErrorCode.IDEMPOTENCY_KEY_REQUIRED.httpStatus()).isEqualTo(400);
        assertThat(ErrorCode.QUOTE_EXPIRED.httpStatus()).isEqualTo(409);
        assertThat(ErrorCode.DISCOUNT_ABOVE_MAX.httpStatus()).isEqualTo(422);
        assertThat(ErrorCode.TENANT_SUSPENDED.httpStatus()).isEqualTo(409);
        assertThat(ErrorCode.PRECONDITION_FAILED.httpStatus()).isEqualTo(412);
        assertThat(ErrorCode.INTERNAL_ERROR.httpStatus()).isEqualTo(500);
    }

    @Test
    void solo_los_errores_reintentables_sugieren_esperar_un_segundo() {
        assertThat(ErrorCode.IDEMPOTENCY_IN_PROGRESS.retryAfterSeconds()).isEqualTo(1);
        assertThat(ErrorCode.CONCURRENT_MODIFICATION.retryAfterSeconds()).isEqualTo(1);
        assertThat(Arrays.stream(ErrorCode.values())
                .filter(code -> code != ErrorCode.IDEMPOTENCY_IN_PROGRESS)
                .filter(code -> code != ErrorCode.CONCURRENT_MODIFICATION)
                .filter(code -> code.retryAfterSeconds() != null)
                .toList()).isEmpty();
    }
}
