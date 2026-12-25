package com.nexsys.marketplace.identity.api;

import com.nexsys.marketplace.identity.app.LocalTokenRequest;
import com.nexsys.marketplace.identity.app.LocalTokenResponse;
import com.nexsys.marketplace.identity.security.LocalTokenIssuer;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.validation.Valid;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Emisor de tokens de demo (WF-12): solo existe con {@code nexsys.security.mode=local} (perfil
 * {@code local} o pruebas). Con {@code mode=oidc} este controlador no se registra: en produccion los
 * tokens los emite el IdP. Queda fuera del contrato OpenAPI ({@link Hidden}).
 */
@RestController
@RequestMapping("/api/v1/auth")
@Hidden
@ConditionalOnProperty(name = "nexsys.security.mode", havingValue = "local")
public class LocalTokenController {

    private final LocalTokenIssuer tokenIssuer;

    public LocalTokenController(LocalTokenIssuer tokenIssuer) {
        this.tokenIssuer = tokenIssuer;
    }

    @PostMapping("/local-token")
    public LocalTokenResponse issue(@Valid @RequestBody LocalTokenRequest request) {
        int tokenVersion = request.tokenVersion() == null ? 1 : request.tokenVersion();
        String token = tokenIssuer.issue(request.tenantId(), request.subject(), request.roles(), tokenVersion);
        return new LocalTokenResponse("Bearer", token, tokenIssuer.ttl().toSeconds());
    }
}
