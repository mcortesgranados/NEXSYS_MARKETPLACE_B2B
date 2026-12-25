package com.nexsys.marketplace.integration.api;

import com.nexsys.marketplace.integration.app.OutboxEventResponse;
import com.nexsys.marketplace.integration.app.OutboxReplayService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Superficie HTTP de integraciones (WF-30, 05 §3.3): replay manual de un evento del outbox en
 * {@code FAILED}. El endpoint corre en el ambito del tenant autenticado; un evento de otro tenant es
 * invisible bajo RLS y responde 404.
 */
@RestController
@RequestMapping("/api/v1/integrations/outbox")
@Tag(name = "Integrations", description = "Outbox transaccional: replay manual de eventos fallidos")
public class IntegrationController {

    private static final String PROBLEM = "application/problem+json";
    private static final String JSON = "application/json";

    private final OutboxReplayService replayService;

    public IntegrationController(OutboxReplayService replayService) {
        this.replayService = replayService;
    }

    @PostMapping("/{id}/replay")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(operationId = "replayOutboxEvent", summary = "Reenvia manualmente un evento del outbox en FAILED",
            description = "Devuelve el evento a PENDING conservando el mismo eventId, con retry_count a cero y sin last_error. Solo se permite desde FAILED; cualquier otro estado responde 409 ILLEGAL_STATE_TRANSITION.")
    @ApiResponses({
            @ApiResponse(responseCode = "202", description = "Evento reencolado en PENDING para el siguiente ciclo del relay",
                    content = @Content(mediaType = JSON, schema = @Schema(implementation = OutboxEventResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED: id con formato invalido",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN: la solicitud no tiene tenant autenticado",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: el evento no existe o no esta en el ambito del tenant",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION: el evento no esta en FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public OutboxEventResponse replay(@PathVariable UUID id) {
        return replayService.replay(id);
    }
}
