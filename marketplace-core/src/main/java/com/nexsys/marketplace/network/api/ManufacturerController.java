package com.nexsys.marketplace.network.api;

import com.nexsys.marketplace.network.app.AuthorizationCheckResponse;
import com.nexsys.marketplace.network.app.AuthorizationResponse;
import com.nexsys.marketplace.network.app.CertificationResponse;
import com.nexsys.marketplace.network.app.GrantAuthorizationRequest;
import com.nexsys.marketplace.network.app.ManufacturerResponse;
import com.nexsys.marketplace.network.app.ManufacturerService;
import com.nexsys.marketplace.network.app.RegisterCertificationRequest;
import com.nexsys.marketplace.network.app.RegisterManufacturerRequest;
import com.nexsys.marketplace.network.app.RevokeAuthorizationRequest;
import com.nexsys.marketplace.shared.api.ActorId;
import com.nexsys.marketplace.shared.security.RequiresPolicy;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Red comercial, fabricantes (WF-05): registro, autorizaciones por partner, certificaciones y consulta de
 * autorizacion. Escrituras: ADMIN o SALES_MANAGER (RBAC + {@code manufacturer:write}); lecturas:
 * cualquier sujeto con {@code manufacturer:read} en la matriz base.
 */
@RestController
@RequestMapping("/api/v1/manufacturers")
@Tag(name = "Red comercial", description = "Fabricantes, programas, autorizaciones y certificaciones")
public class ManufacturerController {

    private static final String PROBLEM = "application/problem+json";
    private static final String WRITE = "hasRole('ADMIN') or hasRole('SALES_MANAGER')";

    private final ManufacturerService manufacturerService;

    public ManufacturerController(ManufacturerService manufacturerService) {
        this.manufacturerService = manufacturerService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "manufacturer", action = "write")
    @Operation(operationId = "registerManufacturer", summary = "Registra un fabricante con sus programas",
            description = "Alta del fabricante (code unico global, pais ISO) y de sus programas. Escribe ManufacturerRegistered en el outbox y deja audit_event encadenado.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Fabricante registrado",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ManufacturerResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "CONFLICT: ya existe el codigo",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ManufacturerResponse register(@Valid @RequestBody RegisterManufacturerRequest request) {
        return manufacturerService.register(request, ActorId.current());
    }

    @PostMapping("/{id}/authorizations")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "manufacturer", action = "write")
    @Operation(operationId = "grantAuthorization", summary = "Concede una autorizacion de fabricante a un partner",
            description = "Crea la autorizacion (tipo, territorio, segmento, vigencia) para un partner del tenant. Escribe AuthorizationGranted en el outbox; 409 CONFLICT si ya hay una ACTIVE identica.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Autorizacion concedida",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = AuthorizationResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: fabricante o partner inexistente en el tenant",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "CONFLICT: autorizacion activa duplicada o fabricante inactivo",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public AuthorizationResponse grant(@PathVariable UUID id, @Valid @RequestBody GrantAuthorizationRequest request) {
        return manufacturerService.grant(id, request, ActorId.current());
    }

    @DeleteMapping("/{id}/authorizations/{authorizationId}")
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "manufacturer", action = "write")
    @Operation(operationId = "revokeAuthorization", summary = "Revoca una autorizacion de fabricante",
            description = "Revoca la autorizacion (revoked_at, revoked_by, motivo) y escribe AuthorizationRevoked. La siguiente evaluacion de AuthorizationPolicy ya la considera no vigente.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Autorizacion revocada",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = AuthorizationResponse.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION: ya estaba revocada",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public AuthorizationResponse revoke(@PathVariable UUID id, @PathVariable UUID authorizationId,
                                        @RequestBody(required = false) RevokeAuthorizationRequest request) {
        return manufacturerService.revoke(id, authorizationId, request, ActorId.current());
    }

    @GetMapping("/{id}/authorizations")
    @RequiresPolicy(resource = "manufacturer", action = "read")
    @Operation(operationId = "listManufacturerAuthorizations", summary = "Lista las autorizaciones de un fabricante",
            description = "Autorizaciones del fabricante, opcionalmente filtradas por partnerId; la mas reciente primero.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Autorizaciones del fabricante",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = AuthorizationResponse.class))),
            @ApiResponse(responseCode = "403", description = "NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: fabricante inexistente",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public List<AuthorizationResponse> list(@PathVariable UUID id,
                                             @RequestParam(required = false) UUID partnerId) {
        return manufacturerService.listAuthorizations(id, partnerId);
    }

    @PostMapping("/{id}/certifications")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "manufacturer", action = "write")
    @Operation(operationId = "registerCertification", summary = "Registra una certificacion de un partner",
            description = "Certificacion del partner en el fabricante con vigencia; una vencida o revocada no habilita la venta que la exige.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Certificacion registrada",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = CertificationResponse.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: fabricante o partner inexistente en el tenant",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "CONFLICT: certificacion duplicada",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public CertificationResponse certify(@PathVariable UUID id,
                                         @Valid @RequestBody RegisterCertificationRequest request) {
        return manufacturerService.registerCertification(id, request, ActorId.current());
    }

    @GetMapping("/{id}/authorization-check")
    @RequiresPolicy(resource = "manufacturer", action = "read")
    @Operation(operationId = "checkManufacturerAuthorization", summary = "Consulta si el partner esta autorizado",
            description = "Evalua AuthorizationPolicy.isAuthorized(partnerId, manufacturerId, territory, segment, onDate): 200 con authorized=true o 403 NOT_AUTHORIZED si no hay autorizacion vigente.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "El partner esta autorizado",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = AuthorizationCheckResponse.class))),
            @ApiResponse(responseCode = "403", description = "NOT_AUTHORIZED: sin autorizacion vigente para territorio/segmento/fecha",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: fabricante inexistente",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public AuthorizationCheckResponse check(@PathVariable UUID id,
                                            @RequestParam UUID partnerId,
                                            @RequestParam String territory,
                                            @RequestParam String segment,
                                            @RequestParam(required = false)
                                            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate onDate) {
        return manufacturerService.checkAuthorization(id, partnerId, territory, segment, onDate);
    }
}
