package com.nexsys.marketplace.identity.api;

import com.nexsys.marketplace.identity.app.ApiCredentialService;
import com.nexsys.marketplace.identity.app.IssueApiCredentialRequest;
import com.nexsys.marketplace.identity.app.IssuedApiCredentialResponse;
import com.nexsys.marketplace.shared.api.ActorId;
import com.nexsys.marketplace.shared.security.RequiresPolicy;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Credenciales de API del tenant (client credentials, WF-12). El secreto en claro solo se devuelve
 * al emitir o rotar; la base guarda el hash. Exige rol {@code ADMIN}.
 */
@RestController
@RequestMapping("/api/v1/api-credentials")
@Tag(name = "Credenciales de API", description = "Emision, rotacion y revocacion de client credentials")
@PreAuthorize("hasRole('ADMIN')")
public class ApiCredentialController {

    private static final String PROBLEM = "application/problem+json";

    private final ApiCredentialService credentialService;

    public ApiCredentialController(ApiCredentialService credentialService) {
        this.credentialService = credentialService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "issueApiCredential", summary = "Emite una credencial de API",
            description = "Genera clientId y secreto; el secreto solo aparece en esta respuesta y se guarda su hash.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Credencial emitida con su secreto (unica vez)",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = IssuedApiCredentialResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN: el token no trae el rol ADMIN", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @RequiresPolicy(resource = "api-credential", action = "issue")
    public IssuedApiCredentialResponse issue(@Valid @RequestBody IssueApiCredentialRequest request) {
        return credentialService.issue(request, ActorId.current());
    }

    @PostMapping("/{id}/rotate")
    @Operation(operationId = "rotateApiCredential", summary = "Rota el secreto de una credencial",
            description = "El secreto anterior sigue valiendo hasta previousSecretValidUntil (ventana de gracia de 24 h).")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Credencial rotada con el nuevo secreto",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = IssuedApiCredentialResponse.class))),
            @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: la credencial no existe en el tenant", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION: la credencial esta revocada", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @RequiresPolicy(resource = "api-credential", action = "rotate")
    public IssuedApiCredentialResponse rotate(@PathVariable UUID id) {
        return credentialService.rotate(id, ActorId.current());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "revokeApiCredential", summary = "Revoca una credencial de API",
            description = "Una credencial revocada no verifica ningun secreto ni se puede rotar.")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Credencial revocada"),
            @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION: ya estaba revocada", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @RequiresPolicy(resource = "api-credential", action = "revoke")
    public void revoke(@PathVariable UUID id) {
        credentialService.revoke(id, ActorId.current());
    }
}
