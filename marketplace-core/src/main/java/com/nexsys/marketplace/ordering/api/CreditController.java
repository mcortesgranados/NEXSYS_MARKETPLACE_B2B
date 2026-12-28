package com.nexsys.marketplace.ordering.api;

import com.nexsys.marketplace.ordering.app.CreditAccountRequest;
import com.nexsys.marketplace.ordering.app.CreditAccountResponse;
import com.nexsys.marketplace.ordering.app.CreditService;
import com.nexsys.marketplace.shared.security.RequiresPolicy;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.ArraySchema;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Cupo de credito del partner (WF-27): consulta de saldos (limite, reservado, consumido, disponible) y
 * alta o cambio de limite. El libro vive en {@code credit_account} (contexto ordering) y su proyeccion
 * de lectura es la vista {@code credit_exposure}.
 */
@RestController
@Tag(name = "Credito", description = "Cupo de credito por partner y moneda (WF-27)")
public class CreditController {

    private static final String PROBLEM = "application/problem+json";
    private static final String JSON = "application/json";

    private final CreditService creditService;

    public CreditController(CreditService creditService) {
        this.creditService = creditService;
    }

    @GetMapping("/api/v1/partners/{partnerId}/credit")
    @RequiresPolicy(resource = "partner", action = "read")
    @Operation(operationId = "listPartnerCredit", summary = "Lineas de credito del partner con saldos y disponible",
            description = "Una linea por moneda. availableAmount = limitAmount - reservedAmount - consumedAmount.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Lineas de credito del partner",
                    content = @Content(mediaType = JSON, schema = @Schema(implementation = CreditAccountResponse.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public List<CreditAccountResponse> list(@PathVariable UUID partnerId) {
        return creditService.list(partnerId);
    }

    @PostMapping("/api/v1/partners/{partnerId}/credit")
    @ResponseStatus(HttpStatus.CREATED)
    @RequiresPolicy(resource = "partner", action = "write")
    @Operation(operationId = "openPartnerCredit", summary = "Abre la linea de credito del partner o cambia su limite",
            description = "Una linea por partner y moneda; si ya existe cambia el limite (422 INVALID_CREDIT_LIMIT si "
                    + "queda por debajo de lo reservado y consumido). Escribe CreditLimitChanged en el outbox.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Linea creada o actualizada",
                    content = @Content(mediaType = JSON, schema = @Schema(implementation = CreditAccountResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: partner inexistente en el tenant",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "422", description = "INVALID_CREDIT_LIMIT",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public CreditAccountResponse open(@PathVariable UUID partnerId, @Valid @RequestBody CreditAccountRequest request) {
        return creditService.openOrChangeLimit(partnerId, request);
    }
}
