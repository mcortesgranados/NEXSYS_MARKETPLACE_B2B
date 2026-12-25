package com.nexsys.marketplace.identity.infra;

import com.nexsys.marketplace.identity.domain.SecretHasher;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Adaptador de {@link SecretHasher} con BCrypt (spring-security-crypto), coste 10.
 *
 * <p><b>Deuda declarada:</b> {@code Argon2PasswordEncoder} de Spring Security exige BouncyCastle
 * ({@code bcprov-jdk18on}), que no esta en el repositorio offline de esta estacion; 05 §7.2 admite
 * "Argon2id o bcrypt". El cambio a Argon2id es sustituir esta clase (TODO(WF-48): empaquetar bcprov).
 * Los secretos de API miden 43 caracteres en base64url, por debajo del limite de 72 bytes de BCrypt.</p>
 */
@Component
public class BcryptSecretHasher implements SecretHasher {

    private static final int STRENGTH = 10;

    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(STRENGTH);

    @Override
    public String hash(String rawSecret) {
        if (rawSecret == null || rawSecret.isBlank()) {
            throw new IllegalArgumentException("El secreto a hashear es obligatorio");
        }
        return encoder.encode(rawSecret);
    }

    @Override
    public boolean matches(String rawSecret, String encodedHash) {
        if (rawSecret == null || rawSecret.isBlank() || encodedHash == null || encodedHash.isBlank()) {
            return false;
        }
        try {
            return encoder.matches(rawSecret, encodedHash);
        } catch (IllegalArgumentException malformed) {
            return false;
        }
    }
}
