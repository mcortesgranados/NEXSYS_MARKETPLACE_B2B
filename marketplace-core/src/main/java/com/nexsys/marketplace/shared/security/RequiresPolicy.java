package com.nexsys.marketplace.shared.security;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Exige que la politica de acceso del tenant permita {@code action} sobre {@code resource} (WF-13,
 * 05 §7.2). La evalua {@code AuthorizationAspect} antes del metodo, con los roles efectivos de la base
 * del tenant (no los del claim) mas las politicas de {@code access_policy}; si deniega responde
 * {@code 403 NOT_AUTHORIZED} y registra el intento en auditoria.
 *
 * <p>Es ABAC y complementa a {@code @PreAuthorize} (RBAC por rol o scope, que responde {@code 403
 * FORBIDDEN}): cuando ambos estan en el mismo metodo, el control por rol corre primero.</p>
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface RequiresPolicy {

    /** Recurso logico: {@code user}, {@code api-credential}, {@code order}, {@code discount}... */
    String resource();

    /** Accion en minusculas: {@code invite}, {@code confirm}, {@code approve}... */
    String action();
}
