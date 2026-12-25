package com.nexsys.marketplace.identity.domain;

/**
 * Puerto de hasheo de secretos (WF-12): el dominio no conoce la libreria criptografica. El adaptador
 * vigente es BCrypt (spring-security-crypto); el contrato admite cambiar a Argon2id sin tocar el
 * dominio (05 §7.2 admite Argon2id o bcrypt).
 */
public interface SecretHasher {

    /** Devuelve el hash codificado (incluye sal y parametros) del secreto en claro. */
    String hash(String rawSecret);

    /** Compara un secreto en claro contra un hash codificado. */
    boolean matches(String rawSecret, String encodedHash);
}
