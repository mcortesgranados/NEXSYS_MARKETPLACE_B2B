package com.nexsys.marketplace.shared.security;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.util.Collection;
import java.util.Objects;
import java.util.UUID;

/**
 * Token autenticado del marketplace (WF-12): extiende el token JWT del resource server con el tenant
 * ({@code tid}) y la version de token ({@code tv}) del JWT, y con el {@code userId} local una vez que
 * {@code TenantContextFilter} lo verifico contra {@code user_account} (token_version y estado ACTIVE).
 *
 * <p>Vive en {@code shared} para que {@code ActorId} pueda leer el actor sin que {@code shared.api}
 * dependa del contexto {@code identity} (PKG-02).</p>
 */
public class MarketplaceAuthenticationToken extends JwtAuthenticationToken {

    private final UUID tenantId;
    private final int tokenVersion;
    private final UUID userId;

    public MarketplaceAuthenticationToken(Jwt jwt, Collection<? extends GrantedAuthority> authorities,
                                          UUID tenantId, int tokenVersion) {
        this(jwt, authorities, tenantId, tokenVersion, null);
    }

    private MarketplaceAuthenticationToken(Jwt jwt, Collection<? extends GrantedAuthority> authorities,
                                           UUID tenantId, int tokenVersion, UUID userId) {
        super(jwt, authorities, jwt.getSubject());
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.tokenVersion = tokenVersion;
        this.userId = userId;
    }

    /** Copia del token con el identificador local del usuario ya verificado. */
    public MarketplaceAuthenticationToken verifiedAs(UUID verifiedUserId) {
        return new MarketplaceAuthenticationToken(getToken(), getAuthorities(), tenantId, tokenVersion,
                Objects.requireNonNull(verifiedUserId, "verifiedUserId"));
    }

    public UUID tenantId() {
        return tenantId;
    }

    public int tokenVersion() {
        return tokenVersion;
    }

    /** Id de {@code user_account}; {@code null} hasta que el filtro de tenant lo verifica. */
    public UUID userId() {
        return userId;
    }

    public String subject() {
        return getToken().getSubject();
    }
}
