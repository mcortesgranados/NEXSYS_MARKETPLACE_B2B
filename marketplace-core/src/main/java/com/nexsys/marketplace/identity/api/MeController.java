package com.nexsys.marketplace.identity.api;

import com.nexsys.marketplace.identity.app.IdentityService;
import com.nexsys.marketplace.identity.app.MeResponse;
import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.shared.security.MarketplaceAuthenticationToken;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ProblemDetail;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Identidad efectiva de la solicitud autenticada (WF-12): usuario local, tenant del token y
 * roles/permisos resueltos bajo RLS. El portal y el copiloto la usan para pintar navegacion y
 * capacidades; nunca se confia en un tenant enviado por el cliente.
 */
@RestController
@RequestMapping("/api/v1/me")
@Tag(name = "Identidad", description = "Identidad efectiva del token")
public class MeController {

    private static final String PROBLEM = "application/problem+json";

    private final IdentityService identityService;

    public MeController(IdentityService identityService) {
        this.identityService = identityService;
    }

    @GetMapping
    @Operation(operationId = "getMe", summary = "Devuelve la identidad efectiva del token",
            description = "Usuario local, tenant del claim tid, sujeto del IdP, estado y roles/permisos del tenant.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Identidad efectiva",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = MeResponse.class))),
            @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED: token ausente, invalido, sin tid o revocado", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public MeResponse me(Authentication authentication) {
        if (!(authentication instanceof MarketplaceAuthenticationToken token) || token.userId() == null) {
            throw new DomainException(ErrorCode.UNAUTHENTICATED, "La solicitud no tiene una identidad verificada");
        }
        return identityService.me(token.userId(), token.subject());
    }
}
