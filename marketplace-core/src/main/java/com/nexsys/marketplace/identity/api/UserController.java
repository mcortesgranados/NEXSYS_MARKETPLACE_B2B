package com.nexsys.marketplace.identity.api;

import com.nexsys.marketplace.identity.app.AssignRoleRequest;
import com.nexsys.marketplace.identity.app.IdentityService;
import com.nexsys.marketplace.identity.app.InviteUserRequest;
import com.nexsys.marketplace.identity.app.RevokeAccessRequest;
import com.nexsys.marketplace.identity.app.UserResponse;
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
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Administracion de usuarios del tenant (WF-12): invitar, asignar rol y revocar acceso. Exige rol
 * {@code ADMIN} en el token; la autorizacion por politica y atributo (ABAC) se añade en WF-13 con
 * {@code @RequiresPolicy}, sin cambiar estos comandos.
 */
@RestController
@RequestMapping("/api/v1/users")
@Tag(name = "Usuarios", description = "Alta, roles y revocacion de usuarios del tenant")
@PreAuthorize("hasRole('ADMIN')")
public class UserController {

    private static final String PROBLEM = "application/problem+json";

    private final IdentityService identityService;

    public UserController(IdentityService identityService) {
        this.identityService = identityService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "inviteUser", summary = "Invita a un usuario al tenant del token",
            description = "Crea user_account INVITED (ACTIVE si se conoce idpSubject) y escribe UserInvited en el outbox.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Usuario creado",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = UserResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN: el token no trae el rol ADMIN", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "CONFLICT: el correo ya existe en el tenant", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @RequiresPolicy(resource = "user", action = "invite")
    public UserResponse invite(@Valid @RequestBody InviteUserRequest request) {
        return identityService.invite(request, ActorId.current());
    }

    @PostMapping("/{id}/roles")
    @Operation(operationId = "assignRole", summary = "Asigna un rol del tenant a un usuario",
            description = "Crea el rol si no existe en el tenant y escribe RoleAssigned en el outbox.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Usuario con sus roles",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = UserResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: el usuario no existe en el tenant", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @RequiresPolicy(resource = "user", action = "assign-role")
    public UserResponse assignRole(@PathVariable UUID id, @Valid @RequestBody AssignRoleRequest request) {
        return identityService.assignRole(id, request, ActorId.current());
    }

    @PostMapping("/{id}/revoke-access")
    @Operation(operationId = "revokeUserAccess", summary = "Suspende al usuario e invalida sus tokens",
            description = "Incrementa token_version (los JWT ya emitidos dejan de servir en la siguiente peticion) y escribe AccessRevoked.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Usuario suspendido y tokens revocados",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = UserResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION: el usuario ya estaba suspendido", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @RequiresPolicy(resource = "user", action = "revoke")
    public UserResponse revokeAccess(@PathVariable UUID id,
                                     @RequestBody(required = false) RevokeAccessRequest request) {
        RevokeAccessRequest command = request == null ? new RevokeAccessRequest(null) : request;
        return identityService.revokeAccess(id, command, ActorId.current());
    }
}
