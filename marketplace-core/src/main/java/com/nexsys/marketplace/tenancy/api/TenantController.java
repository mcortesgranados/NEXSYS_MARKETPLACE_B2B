package com.nexsys.marketplace.tenancy.api;

import com.nexsys.marketplace.tenancy.app.CreateTenantRequest;
import com.nexsys.marketplace.tenancy.app.TenantResponse;
import com.nexsys.marketplace.tenancy.app.TenantService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Superficie HTTP de tenants. No hay listado global: con RLS activa un tenant no enumera a los demas;
 * el listado de plataforma vuelve en WF-12 con el rol platform-admin.
 */
@RestController
@RequestMapping("/api/v1/tenants")
@Tag(name = "Tenants", description = "Alta y consulta de tenants")
public class TenantController {

    private static final String PROBLEM = "application/problem+json";

    private final TenantService tenantService;

    public TenantController(TenantService tenantService) {
        this.tenantService = tenantService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "createTenant", summary = "Crea un tenant",
            description = "Normaliza codigo, moneda y zona horaria; el codigo es unico. Escribe TenantProvisioned en el outbox.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Tenant creado",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = TenantResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED: cuerpo invalido", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "CONFLICT: el codigo ya existe", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @org.springframework.security.access.prepost.PreAuthorize("hasRole('PLATFORM_ADMIN')")
    @com.nexsys.marketplace.shared.security.RequiresPolicy(resource = "tenant", action = "create")
    public TenantResponse create(@Valid @RequestBody CreateTenantRequest request) {
        return tenantService.create(request);
    }

    @GetMapping("/{id}")
    @Operation(operationId = "getTenant", summary = "Consulta un tenant por id")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Tenant encontrado",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = TenantResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED: id con formato invalido", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: el tenant no existe o no esta en el ambito de la solicitud", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR", content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public TenantResponse get(@PathVariable UUID id) {
        return tenantService.get(id);
    }
}
