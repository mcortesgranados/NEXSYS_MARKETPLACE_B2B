package com.nexsys.marketplace.identity.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Configuracion de seguridad (WF-12, prefijo {@code nexsys.security}).
 *
 * <ul>
 *   <li>{@code mode=oidc} (produccion): resource server contra el IdP; {@code issuer-uri} es obligatorio.</li>
 *   <li>{@code mode=local} (solo demo y pruebas): emisor HS256 propio con {@code local.secret} de al
 *       menos 32 bytes y {@code local.ttl} (15 min por omision).</li>
 * </ul>
 */
@ConfigurationProperties(prefix = "nexsys.security")
public class MarketplaceSecurityProperties {

    private String mode = "oidc";
    private String issuerUri = "";
    private final Local local = new Local();

    public String getMode() {
        return mode;
    }

    public void setMode(String mode) {
        this.mode = mode;
    }

    public String getIssuerUri() {
        return issuerUri;
    }

    public void setIssuerUri(String issuerUri) {
        this.issuerUri = issuerUri;
    }

    public Local getLocal() {
        return local;
    }

    public static class Local {

        private String secret = "";
        private Duration ttl = Duration.ofMinutes(15);

        public String getSecret() {
            return secret;
        }

        public void setSecret(String secret) {
            this.secret = secret;
        }

        public Duration getTtl() {
            return ttl;
        }

        public void setTtl(Duration ttl) {
            this.ttl = ttl;
        }
    }
}
