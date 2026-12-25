package com.nexsys.marketplace.shared.domain;

import java.util.Objects;

/**
 * Error de regla de negocio. Lleva el {@link ErrorCode} del catalogo unico para que la API lo traduzca
 * a un problema RFC 9457 sin exponer detalles internos. El mensaje es el detalle legible para una persona.
 */
public class DomainException extends RuntimeException {

    private final ErrorCode errorCode;

    public DomainException(ErrorCode errorCode, String detail) {
        super(detail);
        this.errorCode = Objects.requireNonNull(errorCode, "errorCode");
    }

    public ErrorCode errorCode() {
        return errorCode;
    }

    /** Codigo estable del contrato; equivale a {@code errorCode().code()}. */
    public String code() {
        return errorCode.code();
    }
}
