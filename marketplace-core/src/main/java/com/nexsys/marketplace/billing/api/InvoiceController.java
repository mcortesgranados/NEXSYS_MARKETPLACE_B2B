package com.nexsys.marketplace.billing.api;

import com.nexsys.marketplace.billing.app.AgingBucketResponse;
import com.nexsys.marketplace.billing.app.ApplyPaymentRequest;
import com.nexsys.marketplace.billing.app.CreateCreditNoteRequest;
import com.nexsys.marketplace.billing.app.InvoiceResponse;
import com.nexsys.marketplace.billing.app.InvoiceService;
import com.nexsys.marketplace.billing.app.InvoiceSummaryResponse;
import com.nexsys.marketplace.billing.app.IssueInvoiceRequest;
import com.nexsys.marketplace.billing.domain.InvoiceStatus;
import com.nexsys.marketplace.shared.api.ActorId;
import com.nexsys.marketplace.shared.api.Idempotent;
import com.nexsys.marketplace.shared.idempotency.app.IdempotencyService;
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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/invoices")
@Tag(name = "Billing", description = "Facturacion, notas credito, pagos y cartera (WF-31..WF-33)")
public class InvoiceController {

    private final InvoiceService invoiceService;

    public InvoiceController(InvoiceService invoiceService) {
        this.invoiceService = invoiceService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "issueInvoice", summary = "Emite la factura de una orden FULFILLED",
            description = "Calcula impuestos con la tasa vigente, redondea al centavo, consume el cupo reservado, asigna el numero INV-ANO-000000 y escribe InvoiceIssued en el outbox. Una orden no cumplida responde 409 ORDER_NOT_FULFILLED; una factura activa por el mismo origen responde 409 INVOICE_ALREADY_EXISTS.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Factura emitida"),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ORDER_NOT_FULFILLED | INVOICE_ALREADY_EXISTS | CREDIT_LIMIT_EXCEEDED", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "422", description = "TAX_RATE_UNAVAILABLE", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    })
    @com.nexsys.marketplace.shared.security.RequiresPolicy(resource = "invoice", action = "issue")
    public InvoiceResponse issue(@Valid @RequestBody IssueInvoiceRequest request) {
        return invoiceService.issueFromOrder(request, ActorId.current());
    }

    @GetMapping("/{id}")
    @Operation(operationId = "getInvoice", summary = "Consulta una factura por id")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Factura encontrada"),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    })
    @com.nexsys.marketplace.shared.security.RequiresPolicy(resource = "invoice", action = "read")
    public InvoiceResponse get(@PathVariable UUID id) {
        return invoiceService.get(id);
    }

    @GetMapping
    @Operation(operationId = "listInvoices", summary = "Lista facturas del tenant, opcionalmente por estado")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Facturas del tenant"),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    })
    @com.nexsys.marketplace.shared.security.RequiresPolicy(resource = "invoice", action = "read")
    public List<InvoiceSummaryResponse> list(@RequestParam(required = false) InvoiceStatus status) {
        return invoiceService.list(status);
    }

    @GetMapping("/aging")
    @Operation(operationId = "invoiceAging", summary = "Cartera por buckets CURRENT, 0-30, 31-60, 61-90 y 90+")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Cartera por buckets"),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    })
    @com.nexsys.marketplace.shared.security.RequiresPolicy(resource = "invoice", action = "read")
    public List<AgingBucketResponse> aging(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf) {
        return invoiceService.aging(asOf == null ? LocalDate.now() : asOf);
    }

    @PostMapping("/{id}/credit-notes")
    @Operation(operationId = "createCreditNote", summary = "Emite una nota credito sobre una factura",
            description = "La nota no puede superar el saldo (422 CREDIT_NOTE_EXCEEDS_BALANCE); reduce el cupo consumido y escribe CreditNoteIssued en el outbox.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Nota credito aplicada"),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "422", description = "CREDIT_NOTE_EXCEEDS_BALANCE", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    })
    @com.nexsys.marketplace.shared.security.RequiresPolicy(resource = "invoice", action = "issue")
    public InvoiceResponse creditNote(@PathVariable UUID id, @Valid @RequestBody CreateCreditNoteRequest request) {
        return invoiceService.addCreditNote(id, request, ActorId.current());
    }

    @PostMapping("/{id}/payments")
    @Idempotent
    @Operation(operationId = "applyInvoicePayment", summary = "Aplica un pago parcial o total a una factura",
            description = "Exige Idempotency-Key. Un pago mayor que el saldo responde 422 OVERPAYMENT y no altera la factura; el pago reduce el cupo consumido.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Pago aplicado"),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED | IDEMPOTENCY_KEY_REQUIRED", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION | IDEMPOTENCY_IN_PROGRESS", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "422", description = "OVERPAYMENT | IDEMPOTENCY_KEY_REUSED", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    })
    @com.nexsys.marketplace.shared.security.RequiresPolicy(resource = "invoice", action = "issue")
    public InvoiceResponse payment(
            @PathVariable UUID id,
            @RequestHeader(value = IdempotencyService.HEADER, required = false) String idempotencyKey,
            @Valid @RequestBody ApplyPaymentRequest request) {
        return invoiceService.applyPayment(id, request, ActorId.current());
    }
}
