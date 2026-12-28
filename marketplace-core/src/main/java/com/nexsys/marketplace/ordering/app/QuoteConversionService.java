package com.nexsys.marketplace.ordering.app;

import com.nexsys.marketplace.ordering.domain.OrderLineDraft;
import com.nexsys.marketplace.ordering.domain.Quote;
import com.nexsys.marketplace.ordering.domain.QuoteLine;
import com.nexsys.marketplace.ordering.domain.QuoteLineRepository;
import com.nexsys.marketplace.ordering.domain.QuoteRepository;
import com.nexsys.marketplace.ordering.domain.QuoteStatus;
import com.nexsys.marketplace.ordering.domain.QuoteTransition;
import com.nexsys.marketplace.ordering.domain.QuoteTransitionRepository;
import com.nexsys.marketplace.ordering.domain.QuoteVersion;
import com.nexsys.marketplace.ordering.domain.QuoteVersionRepository;
import com.nexsys.marketplace.ordering.domain.SalesOrder;
import com.nexsys.marketplace.ordering.domain.SalesOrderRepository;
import com.nexsys.marketplace.shared.audit.Audited;
import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.shared.outbox.app.OutboxWriter;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Conversion de una version de cotizacion aceptada en orden de venta (WF-25).
 *
 * <p>Reglas: la cotizacion debe estar {@code ACCEPTED} ({@code 409 QUOTE_NOT_ACCEPTED} si no) y su
 * version vigente es la que se convierte; la vigencia debe seguir abierta ({@code 409 QUOTE_EXPIRED});
 * una version solo se convierte una vez ({@code 409 QUOTE_ALREADY_CONVERTED}, reforzado por el indice
 * unico parcial {@code uk_sales_order_quote_version}). La orden nace con los precios congelados de la
 * version (no se recalcula nada), se envia a {@code PENDING_VALIDATION} y la cotizacion pasa a
 * {@code CONVERTED} con su fila en {@code quote_transition}. Eventos: {@code OrderDraftCreated},
 * {@code OrderPlaced} y {@code QuoteConverted} en el mismo outbox y la misma transaccion.</p>
 */
@Service
public class QuoteConversionService {

    static final String AGGREGATE_TYPE = "Quote";
    static final int EVENT_VERSION = 1;

    private final QuoteRepository quotes;
    private final QuoteVersionRepository versions;
    private final QuoteLineRepository lines;
    private final QuoteTransitionRepository transitions;
    private final SalesOrderRepository orders;
    private final OutboxWriter outboxWriter;
    private final Clock clock;

    public QuoteConversionService(QuoteRepository quotes, QuoteVersionRepository versions, QuoteLineRepository lines,
                                  QuoteTransitionRepository transitions, SalesOrderRepository orders,
                                  OutboxWriter outboxWriter, Clock clock) {
        this.quotes = quotes;
        this.versions = versions;
        this.lines = lines;
        this.transitions = transitions;
        this.orders = orders;
        this.outboxWriter = outboxWriter;
        this.clock = clock;
    }

    @Transactional
    @Audited(action = "QuoteConverted", resourceType = "Quote")
    public OrderResponse convert(UUID quoteId, int versionNumber, String idempotencyKey, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        String key = idempotencyKey == null ? null : idempotencyKey.trim();
        if (key == null || key.isEmpty()) {
            throw new DomainException(ErrorCode.IDEMPOTENCY_KEY_REQUIRED, "La cabecera Idempotency-Key es obligatoria");
        }
        Instant now = clock.instant();
        Quote quote = quotes.findByTenantIdAndId(tenantId, quoteId)
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Cotizacion no encontrada"));
        QuoteVersion version = versions
                .findByTenantIdAndQuoteIdAndVersionNumber(tenantId, quoteId, versionNumber)
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND,
                        "Version " + versionNumber + " no encontrada para la cotizacion"));
        if (quote.getStatus() == QuoteStatus.CONVERTED
                || orders.findByQuoteVersionId(version.getId()).isPresent()) {
            throw new DomainException(ErrorCode.QUOTE_ALREADY_CONVERTED,
                    "La version " + versionNumber + " ya fue convertida en orden");
        }
        if (quote.getStatus() != QuoteStatus.ACCEPTED) {
            throw new DomainException(ErrorCode.QUOTE_NOT_ACCEPTED,
                    "Solo una cotizacion ACCEPTED se convierte; estado actual: " + quote.getStatus());
        }
        if (versionNumber != quote.getCurrentVersion()) {
            throw new DomainException(ErrorCode.QUOTE_NOT_ACCEPTED,
                    "Solo se convierte la version vigente (" + quote.getCurrentVersion() + ")");
        }
        if (!now.isBefore(version.getValidUntil())) {
            throw new DomainException(ErrorCode.QUOTE_EXPIRED, "La cotizacion esta vencida");
        }

        List<QuoteLine> quoteLines = lines.findByTenantIdAndQuoteVersionId(tenantId, version.getId());
        if (quoteLines.isEmpty()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La version no tiene lineas");
        }
        List<OrderLineDraft> drafts = quoteLines.stream()
                .map(line -> new OrderLineDraft(line.getSkuId(), line.getQuantity(), line.getUnitPrice(),
                        line.getDiscountAmount(), line.getTaxAmount(), line.getTermMonths()))
                .toList();

        SalesOrder order = SalesOrder.create(tenantId, quote.getPartnerId(), quote.getEndCustomerId(), quote.getId(),
                version.getId(), null, quote.getCurrency(), key, drafts, actorId);
        order.submit(actorId, "Convertida desde la cotizacion " + quote.getNumber() + " v" + versionNumber);
        SalesOrder saved;
        try {
            saved = orders.saveAndFlush(order);
        } catch (DataIntegrityViolationException duplicate) {
            // Dos conversion concurrentes de la misma version: el indice unico parcial decide; el perdedor es 409.
            throw new DomainException(ErrorCode.QUOTE_ALREADY_CONVERTED,
                    "La version " + versionNumber + " ya tiene una orden");
        }

        outboxWriter.append(tenantId, OrderService.AGGREGATE_TYPE, saved.getId(), "OrderDraftCreated",
                OrderService.EVENT_VERSION, OrderService.payload(saved, null));
        outboxWriter.append(tenantId, OrderService.AGGREGATE_TYPE, saved.getId(), "OrderPlaced",
                OrderService.EVENT_VERSION, OrderService.payload(saved, "Convertida desde cotizacion"));

        quote.markConverted();
        quotes.save(quote);
        transitions.save(QuoteTransition.record(tenantId, quote.getId(), "ACCEPTED", "CONVERTED", actorId,
                "Convertida a orden " + saved.getId(), now));

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("quoteId", quote.getId().toString());
        payload.put("quoteNumber", quote.getNumber());
        payload.put("versionNumber", versionNumber);
        payload.put("partnerId", quote.getPartnerId().toString());
        payload.put("currency", quote.getCurrency());
        payload.put("total", version.getTotal());
        payload.put("status", quote.getStatus().name());
        payload.put("orderId", saved.getId().toString());
        outboxWriter.append(tenantId, AGGREGATE_TYPE, quote.getId(), "QuoteConverted", EVENT_VERSION, payload);

        return OrderResponse.from(saved);
    }
}
