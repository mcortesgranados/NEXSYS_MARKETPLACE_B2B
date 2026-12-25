package com.nexsys.marketplace.identity.security;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Emisor de tokens HS256 para demo y pruebas (WF-12). Solo existe cuando
 * {@code nexsys.security.mode=local}; con {@code mode=oidc} no hay forma de emitir tokens propios.
 * Vida maxima 15 min ({@code nexsys.security.local.ttl}).
 */
@Component
@ConditionalOnProperty(name = "nexsys.security.mode", havingValue = "local")
public class LocalTokenIssuer {

    private static final int MIN_SECRET_BYTES = 32;

    private final JwtEncoder encoder;
    private final Duration ttl;

    public LocalTokenIssuer(MarketplaceSecurityProperties properties) {
        String secret = properties.getLocal().getSecret() == null ? "" : properties.getLocal().getSecret();
        byte[] secretBytes = secret.getBytes(StandardCharsets.UTF_8);
        if (secretBytes.length < MIN_SECRET_BYTES) {
            throw new IllegalStateException(
                    "nexsys.security.local.secret es obligatorio en modo local y debe tener al menos 32 bytes");
        }
        SecretKey key = new SecretKeySpec(secretBytes, "HmacSHA256");
        this.encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
        this.ttl = properties.getLocal().getTtl() == null ? Duration.ofMinutes(15) : properties.getLocal().getTtl();
    }

    /** Emite un token de demo; con {@code tenantId} nulo el token no lleva {@code tid} (prueba de rechazo 401). */
    public String issue(UUID tenantId, String subject, List<String> roles, int tokenVersion) {
        Instant now = Instant.now();
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer("nexsys-local-issuer")
                .issuedAt(now)
                .expiresAt(now.plus(ttl))
                .subject(subject)
                .claim("tv", tokenVersion)
                .claim("roles", roles == null ? List.of() : roles);
        if (tenantId != null) {
            claims.claim("tid", tenantId.toString());
        }
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims.build())).getTokenValue();
    }

    public Duration ttl() {
        return ttl;
    }
}
