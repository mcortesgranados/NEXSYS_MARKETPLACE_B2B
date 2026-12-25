package com.nexsys.marketplace.shared.audit;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marca un metodo de aplicacion como accion auditable (WF-14): al terminar con exito, {@code AuditAspect}
 * escribe un {@code audit_event} encadenado con el actor del token, el {@code correlationId} de la
 * peticion y el {@code resourceId} (componente {@code id} del retorno si es un record; si no, primer
 * argumento {@code UUID}).
 *
 * <p>Los datos de entrada y el resultado se sellan si el argumento o el retorno implementan
 * {@link AuditPayload}. Una excepcion no deja evento: el metodo no se completo.</p>
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface Audited {

    /** Accion en PascalCase: {@code UserInvited}, {@code OrderConfirmed}, {@code ApiCredentialRevoked}... */
    String action();

    /** Tipo de recurso: {@code UserAccount}, {@code SalesOrder}, {@code ApiCredential}... */
    String resourceType();
}
