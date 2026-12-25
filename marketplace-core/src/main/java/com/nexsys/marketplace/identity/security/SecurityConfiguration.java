package com.nexsys.marketplace.identity.security;

import com.nexsys.marketplace.identity.app.TokenVerifier;
import com.nexsys.marketplace.shared.security.SecurityProblemWriter;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtDecoders;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;

/**
 * Resource server OAuth2/JWT del marketplace (WF-12). Todo {@code /api/**} exige token salvo el
 * emisor local de demo; {@code /v3/api-docs} y Swagger quedan abiertos para el contrato.
 *
 * <p>El filtro de tenant ({@link TenantContextFilter}) va dentro de la cadena, despues de autorizar:
 * fija {@code TenantContextHolder} y el {@code MDC.tenantId}, y verifica {@code token_version}. Los
 * filtros de aplicacion que necesitan tenant (idempotencia) corren despues de la cadena de seguridad.</p>
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@EnableConfigurationProperties(MarketplaceSecurityProperties.class)
public class SecurityConfiguration {

    private static final String[] PUBLIC_PATHS = {
            "/v3/api-docs", "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html", "/error"
    };

    @Bean
    public JwtDecoder jwtDecoder(MarketplaceSecurityProperties properties) {
        String mode = properties.getMode() == null ? "oidc" : properties.getMode().trim().toLowerCase();
        if ("oidc".equals(mode)) {
            String issuerUri = properties.getIssuerUri();
            if (issuerUri == null || issuerUri.isBlank()) {
                throw new IllegalStateException(
                        "nexsys.security.mode=oidc exige nexsys.security.issuer-uri (NEXSYS_OIDC_ISSUER_URI)");
            }
            return JwtDecoders.fromIssuerLocation(issuerUri.trim());
        }
        if ("local".equals(mode)) {
            byte[] secret = properties.getLocal().getSecret() == null
                    ? new byte[0] : properties.getLocal().getSecret().getBytes(StandardCharsets.UTF_8);
            if (secret.length < 32) {
                throw new IllegalStateException(
                        "nexsys.security.local.secret es obligatorio en modo local y debe tener al menos 32 bytes");
            }
            SecretKey key = new SecretKeySpec(secret, "HmacSHA256");
            return NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        }
        throw new IllegalStateException("nexsys.security.mode invalido: " + properties.getMode());
    }

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            JwtTenantAuthenticationConverter converter,
            JwtDecoder jwtDecoder,
            TokenVerifier tokenVerifier,
            SecurityProblemWriter problemWriter,
            ProblemAuthenticationEntryPoint entryPoint,
            ProblemAccessDeniedHandler accessDeniedHandler) throws Exception {

        TenantContextFilter tenantContextFilter = new TenantContextFilter(tokenVerifier, problemWriter);

        http
                .csrf(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(PUBLIC_PATHS).permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/local-token").permitAll()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(oauth -> oauth
                        .jwt(jwt -> jwt.decoder(jwtDecoder).jwtAuthenticationConverter(converter))
                        .authenticationEntryPoint(entryPoint))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(entryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                .addFilterAfter(tenantContextFilter, AuthorizationFilter.class);
        return http.build();
    }
}
