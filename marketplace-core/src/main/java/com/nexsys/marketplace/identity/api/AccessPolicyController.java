package com.nexsys.marketplace.identity.api;

import com.nexsys.marketplace.identity.app.AccessPolicyRequest;
import com.nexsys.marketplace.identity.app.AccessPolicyResponse;
import com.nexsys.marketplace.identity.app.AccessPolicyService;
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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Politicas de acceso del tenant (WF-13): definir y listar reglas declarativas ({@code subject},
 * {@code resource}, {@code action}, {@code condition}, {@code effect}). Se suman a la matriz rol x
 * accion del {@code PermissionCatalog}; {@code DENY} prevalece y, sin politica que permita, se deniega.
 */
@RestController
@RequestMapping("/api/v1/access-policies")
@Tag(name = "Autorizacion", description = "Politicas de acceso por atributo (ABAC) del tenant")
@PreAuthorize("hasRole('ADMIN')")
public class AccessPolicyController {

    private static final String PROBLEM = "application/problem+json";

    private final AccessPolicyService accessPolicyService;

    public AccessPolicyController(AccessPolicyService accessPolicyService) {
        this.accessPolicyService = accessPolicyService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequiresPolicy(resource = "access-policy", action = "write")
    @Operation(operationId = "defineAccessPolicy", summary = "Define una politica de acceso del tenant",
            description = "Crea la politica (subject, resource, action, condition, effect, priority) y escribe AccessPolicyDefined en la auditoria. DENY prevalece sobre ALLOW y, si ninguna politica permite, la accion se deniega con 403 NOT_AUTHORIZED.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Politica creada",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = AccessPolicyResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED: sujeto, recurso, accion o condicion invalidos",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN: el token no trae el rol ADMIN | NOT_AUTHORIZED: la politica lo deniega",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "429", description = "TOO_MANY_REQUESTS: limite de tasa con Retry-After",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public AccessPolicyResponse define(@Valid @RequestBody AccessPolicyRequest request) {
        return accessPolicyService.define(request, ActorId.current());
    }

    @GetMapping
    @RequiresPolicy(resource = "access-policy", action = "read")
    @Operation(operationId = "listAccessPolicies", summary = "Lista las politicas de acceso del tenant")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Politicas del tenant ordenadas por creacion",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = AccessPolicyResponse.class))),
            @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public List<AccessPolicyResponse> list() {
        return accessPolicyService.list();
    }
}
