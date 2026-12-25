package com.nexsys.marketplace.shared.api;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marca un comando HTTP que crea o cambia efectos (05 §3.1): el {@link IdempotencyFilter} exige
 * {@code Idempotency-Key}, ejecuta el caso de uso y la insercion del registro de idempotencia en la
 * misma transaccion, y reproduce la respuesta guardada ante un reintento con la misma clave y cuerpo.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface Idempotent {
}
