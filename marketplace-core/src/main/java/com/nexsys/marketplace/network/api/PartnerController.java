package com.nexsys.marketplace.network.api;

import com.nexsys.marketplace.network.app.AddPartnerAddressRequest;
import com.nexsys.marketplace.network.app.AddPartnerContactRequest;
import com.nexsys.marketplace.network.app.BlockPartnerRequest;
import com.nexsys.marketplace.network.app.ChangeCreditLimitRequest;
import com.nexsys.marketplace.network.app.EndCustomerResponse;
import com.nexsys.marketplace.network.app.PartnerAddressResponse;
import com.nexsys.marketplace.network.app.PartnerContactResponse;
import com.nexsys.marketplace.network.app.PartnerResponse;
import com.nexsys.marketplace.network.app.PartnerService;
import com.nexsys.marketplace.network.app.RegisterEndCustomerRequest;
import com.nexsys.marketplace.network.app.RegisterPartnerRequest;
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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Red comercial, partners y clientes finales (WF-07): alta de partner con perfil de credito, contactos,
 * direcciones (inmutables: sin PUT ni DELETE), bloqueo, cambio de limite y clientes finales.
 * Escrituras: {@code ADMIN} o {@code SALES_MANAGER} y {@code partner:write}; lecturas: {@code partner:read}.
 */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "Red comercial", description = "Partners, contactos, direcciones, credito y clientes finales")
public class PartnerController {

    private static final String PROBLEM = "application/problem+json";
    private static final String WRITE = "hasRole('ADMIN') or hasRole('SALES_MANAGER')";

    private final PartnerService partnerService;

    public PartnerController(PartnerService partnerService) {
        this.partnerService = partnerService;
    }

    @PostMapping("/partners")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "partner", action = "write")
    @Operation(operationId = "registerPartner", summary = "Registra un partner con su perfil comercial y de credito",
            description = "Alta del partner (code unico por tenant, tipo, tier, cupo y moneda, padre opcional, territorio, segmento y plazo). Escribe PartnerRegistered en el outbox y deja audit_event PartnerRegistered.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Partner registrado",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = PartnerResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: el partner padre no es del tenant",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "CONFLICT: codigo de partner duplicado",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "422", description = "INVALID_CREDIT_LIMIT: limite negativo",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public PartnerResponse register(@Valid @RequestBody RegisterPartnerRequest request) {
        return partnerService.register(request, ActorId.current());
    }

    @PostMapping("/partners/{id}/contacts")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "partner", action = "write")
    @Operation(operationId = "addPartnerContact", summary = "Añade un contacto a un partner",
            description = "Contacto (nombre, correo unico en el partner, telefono, rol). Deja audit_event PartnerContactAdded.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Contacto creado",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = PartnerContactResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: partner inexistente en el tenant",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "CONFLICT: correo de contacto duplicado",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public PartnerContactResponse addContact(@PathVariable UUID id, @Valid @RequestBody AddPartnerContactRequest request) {
        return partnerService.addContact(id, request, ActorId.current());
    }

    @DeleteMapping("/partners/{id}/contacts/{contactId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "partner", action = "write")
    @Operation(operationId = "removePartnerContact", summary = "Da de baja un contacto del partner",
            description = "Borra el contacto; no altera las ordenes ya emitidas (la orden no referencia al contacto).")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Contacto eliminado"),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: contacto o partner inexistente en el tenant",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public void removeContact(@PathVariable UUID id, @PathVariable UUID contactId) {
        partnerService.removeContact(id, contactId, ActorId.current());
    }

    @PostMapping("/partners/{id}/addresses")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "partner", action = "write")
    @Operation(operationId = "addPartnerAddress", summary = "Añade una direccion al partner",
            description = "Direccion FISCAL o SHIPPING inmutable: no hay PUT ni DELETE; para cambiarla se crea otra.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Direccion creada",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = PartnerAddressResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: partner inexistente en el tenant",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public PartnerAddressResponse addAddress(@PathVariable UUID id, @Valid @RequestBody AddPartnerAddressRequest request) {
        return partnerService.addAddress(id, request, ActorId.current());
    }

    @PostMapping("/partners/{id}/block")
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "partner", action = "write")
    @Operation(operationId = "blockPartner", summary = "Bloquea un partner por riesgo o credito",
            description = "Pasa el partner a BLOCKED y su riskStatus a BLOCKED (canOrder deja de ser cierto); escribe PartnerBlocked en el outbox. 409 ILLEGAL_STATE_TRANSITION si ya estaba bloqueado.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Partner bloqueado",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = PartnerResponse.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION: ya estaba bloqueado",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public PartnerResponse block(@PathVariable UUID id,
                                 @RequestBody(required = false) BlockPartnerRequest request) {
        return partnerService.block(id, request == null ? null : request.reason(), ActorId.current());
    }

    @PatchMapping("/partners/{id}/credit")
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "partner", action = "write")
    @Operation(operationId = "changeCreditLimit", summary = "Cambia el limite de credito del partner",
            description = "Nuevo limite y moneda; un limite negativo es 422 INVALID_CREDIT_LIMIT. Escribe CreditLimitChanged en el outbox y deja audit_event CreditLimitChanged.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Limite actualizado",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = PartnerResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "422", description = "INVALID_CREDIT_LIMIT: limite negativo",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public PartnerResponse changeCreditLimit(@PathVariable UUID id,
                                             @Valid @RequestBody ChangeCreditLimitRequest request) {
        return partnerService.changeCreditLimit(id, request, ActorId.current());
    }

    @PostMapping("/end-customers")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "partner", action = "write")
    @Operation(operationId = "registerEndCustomer", summary = "Registra un cliente final de un reseller",
            description = "El reseller debe ser un partner RESELLER del tenant; el cliente final no se comparte entre resellers. Deja audit_event EndCustomerRegistered.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Cliente final registrado",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = EndCustomerResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED: el partner no es RESELLER",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: el reseller no es del tenant",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "CONFLICT: identificador fiscal duplicado en el reseller",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public EndCustomerResponse registerEndCustomer(@Valid @RequestBody RegisterEndCustomerRequest request) {
        return partnerService.registerEndCustomer(request, ActorId.current());
    }

    @GetMapping("/end-customers")
    @RequiresPolicy(resource = "partner", action = "read")
    @Operation(operationId = "listEndCustomers", summary = "Lista los clientes finales del tenant o de un reseller",
            description = "Con resellerId filtra por reseller del tenant (404 si no es del tenant); el otro tenant no los ve por la RLS.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Clientes finales",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = EndCustomerResponse.class))),
            @ApiResponse(responseCode = "403", description = "NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: el reseller no es del tenant",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public List<EndCustomerResponse> listEndCustomers(@RequestParam(required = false) UUID resellerId) {
        return partnerService.listEndCustomers(resellerId);
    }
}
