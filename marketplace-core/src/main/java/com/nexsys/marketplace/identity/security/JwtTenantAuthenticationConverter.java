package com.nexsys.marketplace.identity.security;

import com.nexsys.marketplace.shared.security.MarketplaceAuthenticationToken;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Convierte el JWT del IdP en {@link MarketplaceAuthenticationToken} (WF-12). Contrato de claims:
 * {@code sub} (sujeto del IdP), {@code tid} (UUID del tenant, obligatorio), {@code tv} (token_version,
 * obligatorio), {@code roles} (lista o texto separado por espacios) y {@code scope}. Un token sin
 * {@code tid} o sin {@code tv} no autentica: se rechaza con {@code invalid_token} y la API responde
 * {@code 401 UNAUTHENTICATED}.
 */
@Component
public class JwtTenantAuthenticationConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    private static final String ROLE_PREFIX = "ROLE_";
    private static final String SCOPE_PREFIX = "SCOPE_";

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        UUID tenantId = readTenantId(jwt);
        int tokenVersion = readTokenVersion(jwt);
        return new MarketplaceAuthenticationToken(jwt, readAuthorities(jwt), tenantId, tokenVersion);
    }

    private static UUID readTenantId(Jwt jwt) {
        String raw = jwt.getClaimAsString("tid");
        if (raw == null || raw.isBlank()) {
            throw invalid("El token no trae el claim obligatorio tid (tenant)");
        }
        try {
            return UUID.fromString(raw.trim());
        } catch (IllegalArgumentException malformed) {
            throw invalid("El claim tid no es un UUID valido");
        }
    }

    private static int readTokenVersion(Jwt jwt) {
        Object raw = jwt.getClaim("tv");
        if (raw == null) {
            throw invalid("El token no trae el claim obligatorio tv (token_version)");
        }
        if (raw instanceof Number number) {
            return number.intValue();
        }
        try {
            return Integer.parseInt(raw.toString().trim());
        } catch (NumberFormatException malformed) {
            throw invalid("El claim tv no es numerico");
        }
    }

    static List<GrantedAuthority> readAuthorities(Jwt jwt) {
        Set<GrantedAuthority> authorities = new LinkedHashSet<>();
        for (String role : readRoles(jwt)) {
            String normalized = role.trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "_");
            if (!normalized.isEmpty()) {
                authorities.add(new SimpleGrantedAuthority(ROLE_PREFIX + normalized));
            }
        }
        String scope = jwt.getClaimAsString("scope");
        if (scope != null) {
            for (String part : scope.trim().split("\\s+")) {
                if (!part.isBlank()) {
                    authorities.add(new SimpleGrantedAuthority(SCOPE_PREFIX + part));
                }
            }
        }
        return List.copyOf(authorities);
    }

    private static List<String> readRoles(Jwt jwt) {
        Object raw = jwt.getClaim("roles");
        if (raw == null) {
            return List.of();
        }
        if (raw instanceof Collection<?> collection) {
            List<String> roles = new ArrayList<>();
            for (Object item : collection) {
                if (item != null) {
                    roles.add(item.toString());
                }
            }
            return roles;
        }
        return Arrays.stream(raw.toString().split("[\\s,]+")).filter(value -> !value.isBlank()).toList();
    }

    private static OAuth2AuthenticationException invalid(String description) {
        return new OAuth2AuthenticationException(new OAuth2Error("invalid_token", description, null));
    }
}
