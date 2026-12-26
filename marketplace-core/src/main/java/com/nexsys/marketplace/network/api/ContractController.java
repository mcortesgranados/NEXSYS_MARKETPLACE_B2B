package com.nexsys.marketplace.network.api;

import com.nexsys.marketplace.network.app.AddContractRuleRequest;
import com.nexsys.marketplace.network.app.ApplicableRuleResponse;
import com.nexsys.marketplace.network.app.ConsumeCommitmentRequest;
import com.nexsys.marketplace.network.app.ContractCommitmentResponse;
import com.nexsys.marketplace.network.app.ContractResponse;
import com.nexsys.marketplace.network.app.ContractRuleResponse;
import com.nexsys.marketplace.network.app.ContractService;
import com.nexsys.marketplace.network.app.ExpireDueResponse;
import com.nexsys.marketplace.network.app.OpenCommitmentRequest;
import com.nexsys.marketplace.network.app.SignContractRequest;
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
 * Red comercial, contratos (WF-08): firma, reglas, compromisos, activacion, suspension, terminacion,
 * consumo, reglas aplicables y vencimiento. Escrituras: {@code ADMIN} o {@code SALES_MANAGER} y
 * {@code contract:write}; lecturas: {@code contract:read}.
 */
@RestController
@RequestMapping("/api/v1/contracts")
@Tag(name = "Red comercial", description = "Contratos, reglas, compromisos y reglas aplicables")
public class ContractController {

    private static final String PROBLEM = "application/problem+json";
    private static final String WRITE = "hasRole('ADMIN') or hasRole('SALES_MANAGER')";

    private final ContractService contractService;

    public ContractController(ContractService contractService) {
        this.contractService = contractService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "contract", action = "write")
    @Operation(operationId = "signContract", summary = "Firma un contrato en DRAFT",
            description = "Alta del contrato (partner y fabricante del tenant, codigo unico por tenant, tipo, moneda, vigencia y credito). Escribe ContractSigned en el outbox.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Contrato firmado en DRAFT",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ContractResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: partner o fabricante inexistente",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "CONFLICT: codigo de contrato duplicado",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ContractResponse sign(@Valid @RequestBody SignContractRequest request) {
        return contractService.sign(request, ActorId.current());
    }

    @GetMapping
    @RequiresPolicy(resource = "contract", action = "read")
    @Operation(operationId = "listContracts", summary = "Lista los contratos del tenant o de un partner",
            description = "Contratos con sus reglas y compromisos, mas recientes primero; filtro opcional partnerId.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Contratos",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ContractResponse.class))),
            @ApiResponse(responseCode = "403", description = "NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public List<ContractResponse> list(@RequestParam(required = false) UUID partnerId) {
        return contractService.list(partnerId);
    }

    @PostMapping("/{id}/rules")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "contract", action = "write")
    @Operation(operationId = "addContractRule", summary = "Añade una regla al contrato",
            description = "Regla (tipo, ambito y scopeRef, value JSON, prioridad y si se apila). 409 CONFLICT si ya hay una regla del mismo tipo con igual prioridad.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Regla creada",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ContractRuleResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "CONFLICT | ILLEGAL_STATE_TRANSITION",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ContractRuleResponse addRule(@PathVariable UUID id, @Valid @RequestBody AddContractRuleRequest request) {
        return contractService.addRule(id, request, ActorId.current());
    }

    @PostMapping("/{id}/commitments")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "contract", action = "write")
    @Operation(operationId = "openContractCommitment", summary = "Abre un compromiso por periodo",
            description = "Compromiso con minimo de cantidad y/o monto y su moneda; 409 CONFLICT si ya hay uno en ese periodo.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Compromiso abierto",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ContractCommitmentResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "CONFLICT | ILLEGAL_STATE_TRANSITION",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ContractCommitmentResponse openCommitment(@PathVariable UUID id,
                                                     @Valid @RequestBody OpenCommitmentRequest request) {
        return contractService.openCommitment(id, request, ActorId.current());
    }

    @PostMapping("/{id}/activate")
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "contract", action = "write")
    @Operation(operationId = "activateContract", summary = "Activa el contrato",
            description = "DRAFT o SUSPENDED -> ACTIVE; exige al menos una regla; escribe ContractActivated. 409 ILLEGAL_STATE_TRANSITION desde EXPIRED, TERMINATED o ACTIVE o si no tiene reglas.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Contrato activo",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ContractResponse.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ContractResponse activate(@PathVariable UUID id) {
        return contractService.activate(id, ActorId.current());
    }

    @PostMapping("/{id}/suspend")
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "contract", action = "write")
    @Operation(operationId = "suspendContract", summary = "Suspende el contrato",
            description = "ACTIVE -> SUSPENDED; 409 ILLEGAL_STATE_TRANSITION si no esta ACTIVE.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Contrato suspendido",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ContractResponse.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ContractResponse suspend(@PathVariable UUID id) {
        return contractService.suspend(id, ActorId.current());
    }

    @PostMapping("/{id}/terminate")
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "contract", action = "write")
    @Operation(operationId = "terminateContract", summary = "Termina el contrato",
            description = "Pasa a TERMINATED; 409 ILLEGAL_STATE_TRANSITION si ya lo estaba.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Contrato terminado",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ContractResponse.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ContractResponse terminate(@PathVariable UUID id) {
        return contractService.terminate(id, ActorId.current());
    }

    @PostMapping("/{id}/commitments/{commitmentId}/consume")
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "contract", action = "write")
    @Operation(operationId = "consumeContractCommitment", summary = "Acumula consumo en un compromiso",
            description = "Solo suma (cantidad y monto no negativos); marca MET al alcanzar el minimo. Deja audit_event ContractCommitmentConsumed.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Compromiso actualizado",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ContractCommitmentResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION: compromiso CLOSED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ContractCommitmentResponse consume(@PathVariable UUID id, @PathVariable UUID commitmentId,
                                              @Valid @RequestBody ConsumeCommitmentRequest request) {
        return contractService.consume(id, commitmentId, request, ActorId.current());
    }

    @GetMapping("/applicable-rules")
    @RequiresPolicy(resource = "contract", action = "read")
    @Operation(operationId = "listApplicableContractRules", summary = "Reglas aplicables por partner, fabricante y SKU",
            description = "ContractEvaluator.applicableRules(partnerId, manufacturerId, skuId, onDate): contratos ACTIVE y vigentes en onDate (hoy si se omite), ordenadas por prioridad y especificidad SKU > PRODUCT > CATEGORY > MANUFACTURER. Un contrato vencido no devuelve reglas.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Reglas aplicables en orden",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApplicableRuleResponse.class))),
            @ApiResponse(responseCode = "403", description = "NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: partner inexistente en el tenant",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public List<ApplicableRuleResponse> applicableRules(@RequestParam UUID partnerId,
                                                       @RequestParam UUID manufacturerId,
                                                       @RequestParam(required = false) UUID skuId,
                                                       @RequestParam(required = false)
                                                       @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate onDate) {
        return contractService.applicableRules(partnerId, manufacturerId, skuId, onDate);
    }

    @PostMapping("/expire-due")
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "contract", action = "write")
    @Operation(operationId = "expireDueContracts", summary = "Vence los contratos activos con validTo anterior a hoy",
            description = "Marca EXPIRED los contratos ACTIVE vencidos del tenant y escribe ContractExpired por cada uno; devuelve cuantos vencieron.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Contratos vencidos",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ExpireDueResponse.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ExpireDueResponse expireDue() {
        return contractService.expireDue();
    }
}
