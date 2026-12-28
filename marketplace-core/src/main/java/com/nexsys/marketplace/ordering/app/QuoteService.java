package com.nexsys.marketplace.ordering.app;

import com.nexsys.marketplace.ordering.domain.Cart;
import com.nexsys.marketplace.ordering.domain.CartLine;
import com.nexsys.marketplace.ordering.domain.CartLineRepository;
import com.nexsys.marketplace.ordering.domain.CartPrice;
import com.nexsys.marketplace.ordering.domain.CartPricingPort;
import com.nexsys.marketplace.ordering.domain.CartRepository;
import com.nexsys.marketplace.ordering.domain.Quote;
import com.nexsys.marketplace.ordering.domain.QuoteLine;
import com.nexsys.marketplace.ordering.domain.QuoteLineRepository;
import com.nexsys.marketplace.ordering.domain.QuoteRepository;
import com.nexsys.marketplace.ordering.domain.QuoteSnapshot;
import com.nexsys.marketplace.ordering.domain.QuoteTotals;
import com.nexsys.marketplace.ordering.domain.QuoteStatus;
import com.nexsys.marketplace.ordering.domain.QuoteVersion;
import com.nexsys.marketplace.ordering.domain.QuoteVersionRepository;
import com.nexsys.marketplace.shared.audit.Audited;
import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.shared.outbox.app.OutboxWriter;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Cotizacion versionada e inmutable (WF-23). {@code createFromCart} congela las lineas del carrito en la
 * version 1 (copia precio, calculo y disponibilidad observada; marca el carrito CONVERTED) y
 * {@code newVersion} crea la version siguiente: cambia cantidad o lineas, deja la anterior SUPERSEDED y
 * conserva intactos sus totales y su {@code snapshotHash}. Una linea con precio vencido al versionar es
 * {@code 409 PRICE_EXPIRED}. Los impuestos van en cero en WF-23 (la integracion con el motor tributario
 * de WF-18 llega con la factura).
 */
@Service
public class QuoteService {

    private final QuoteRepository quotes;
    private final QuoteVersionRepository versions;
    private final QuoteLineRepository lines;
    private final CartRepository carts;
    private final CartLineRepository cartLines;
    private final CartPricingPort pricing;
    private final OutboxWriter outboxWriter;
    private final Clock clock;

    public QuoteService(QuoteRepository quotes, QuoteVersionRepository versions, QuoteLineRepository lines,
                        CartRepository carts, CartLineRepository cartLines, CartPricingPort pricing,
                        OutboxWriter outboxWriter, Clock clock) {
        this.quotes = quotes;
        this.versions = versions;
        this.lines = lines;
        this.carts = carts;
        this.cartLines = cartLines;
        this.pricing = pricing;
        this.outboxWriter = outboxWriter;
        this.clock = clock;
    }

    @Transactional
    @Audited(action = "QuoteCreated", resourceType = "Quote")
    public QuoteResponse createFromCart(CreateQuoteRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        Instant now = clock.instant();
        Cart cart = carts.findByTenantIdAndId(tenantId, request.cartId())
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Carrito no encontrado"));
        cart.requireActive(now);
        List<CartLine> cartLineList = cartLines.findByTenantIdAndCartIdOrderByCreatedAtAsc(tenantId, cart.getId());
        if (cartLineList.isEmpty()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El carrito no tiene lineas");
        }
        List<LineInput> inputs = new ArrayList<>();
        for (CartLine line : cartLineList) {
            if (!line.isPriceValidAt(now)) {
                throw new DomainException(ErrorCode.PRICE_EXPIRED,
                        "El precio de la linea del SKU " + line.getSkuId() + " esta vencido");
            }
            inputs.add(new LineInput(line.getSkuId(), line.getQuantity(), line.getTermMonths(), line.getUnitPrice(),
                    line.getFinalPrice(), line.getPriceCalculationId(), line.getPriceValidUntil(),
                    line.getAvailabilityAtp(), line.getAvailabilityObservedAt()));
        }
        int number = Objects.requireNonNullElse(quotes.nextNumber(tenantId), 1);
        Quote quote = quotes.save(Quote.create(tenantId, number, cart.getPartnerId(), cart.getEndCustomerId(),
                cart.getCurrency(), actorId, now));
        QuoteVersion version = issue(tenantId, quote, 1, inputs, actorId, now);
        cart.markConverted();
        carts.save(cart);
        publish(tenantId, "QuoteCreated", quote, version, null);
        return QuoteResponse.from(quote, version, views(tenantId, version));
    }

    @Transactional
    @Audited(action = "QuoteVersioned", resourceType = "Quote")
    public QuoteResponse newVersion(UUID quoteId, QuoteVersionRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        Instant now = clock.instant();
        Quote quote = quotes.findByTenantIdAndId(tenantId, quoteId)
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Cotizacion no encontrada"));
        QuoteVersion current = versions.findLatest(tenantId, quoteId)
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Version no encontrada"));
        if (current.getStatus() != QuoteVersion.Status.ACTIVE) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, "La version vigente no esta ACTIVE");
        }
        List<QuoteLine> currentLines = lines.findByTenantIdAndQuoteVersionId(tenantId, current.getId());
        List<LineInput> inputs = new ArrayList<>();
        if (request == null || request.lines() == null || request.lines().isEmpty()) {
            for (QuoteLine line : currentLines) {
                if (!line.getPriceValidUntil().isAfter(now)) {
                    throw new DomainException(ErrorCode.PRICE_EXPIRED,
                            "El precio de la linea del SKU " + line.getSkuId() + " esta vencido");
                }
                inputs.add(new LineInput(line.getSkuId(), line.getQuantity(), line.getTermMonths(),
                        line.getUnitPrice(), line.getTotal(), line.getPriceCalculationId(), line.getPriceValidUntil(),
                        line.getAvailabilityAtp(), line.getAvailabilityObservedAt()));
            }
        } else {
            for (QuoteVersionRequest.Line requested : request.lines()) {
                QuoteLine carried = currentLines.stream()
                        .filter(line -> line.getSkuId().equals(requested.skuId())
                                && Objects.equals(line.getTermMonths(), requested.termMonths()))
                        .findFirst().orElse(null);
                if (carried != null) {
                    if (!carried.getPriceValidUntil().isAfter(now)) {
                        throw new DomainException(ErrorCode.PRICE_EXPIRED,
                                "El precio de la linea del SKU " + carried.getSkuId() + " esta vencido");
                    }
                    inputs.add(new LineInput(carried.getSkuId(), requested.quantity(), carried.getTermMonths(),
                            carried.getUnitPrice(),
                            carried.getUnitPrice().multiply(BigDecimal.valueOf(requested.quantity()))
                                    .setScale(4, java.math.RoundingMode.HALF_UP),
                            carried.getPriceCalculationId(), carried.getPriceValidUntil(), carried.getAvailabilityAtp(),
                            carried.getAvailabilityObservedAt()));
                } else {
                    CartPrice price = pricing.quote(quote.getPartnerId(), requested.skuId(), requested.quantity(),
                            requested.termMonths());
                    inputs.add(new LineInput(requested.skuId(), requested.quantity(), requested.termMonths(),
                            price.unitPrice(), price.finalPrice(), price.priceCalculationId(), price.validUntil(),
                            null, null));
                }
            }
        }
        int next = current.getVersionNumber() + 1;
        current.markSuperseded();
        versions.save(current);
        QuoteVersion version = issue(tenantId, quote, next, inputs, actorId, now);
        quote.advanceTo(next);
        quotes.save(quote);
        publish(tenantId, "QuoteVersioned", quote, version, current.getVersionNumber());
        return QuoteResponse.from(quote, version, views(tenantId, version));
    }

    @Transactional(readOnly = true)
    public QuoteResponse get(UUID quoteId) {
        UUID tenantId = TenantContextHolder.require();
        Quote quote = quotes.findByTenantIdAndId(tenantId, quoteId)
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Cotizacion no encontrada"));
        QuoteVersion version = versions.findByTenantIdAndQuoteIdAndVersionNumber(tenantId, quoteId,
                        quote.getCurrentVersion())
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Version no encontrada"));
        return QuoteResponse.from(quote, version, views(tenantId, version));
    }

    @Transactional(readOnly = true)
    public QuoteResponse getVersion(UUID quoteId, int versionNumber) {
        UUID tenantId = TenantContextHolder.require();
        Quote quote = quotes.findByTenantIdAndId(tenantId, quoteId)
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Cotizacion no encontrada"));
        QuoteVersion version = versions.findByTenantIdAndQuoteIdAndVersionNumber(tenantId, quoteId, versionNumber)
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Version no encontrada"));
        return QuoteResponse.from(quote, version, views(tenantId, version));
    }

    private QuoteVersion issue(UUID tenantId, Quote quote, int versionNumber, List<LineInput> inputs, UUID actorId,
                               Instant now) {
        UUID versionId = UUID.randomUUID();
        List<QuoteLine> built = inputs.stream()
                .map(input -> QuoteLine.create(tenantId, versionId, input.skuId(), input.quantity(), input.termMonths(),
                        input.unitPrice(), input.total(), input.priceCalculationId(), input.priceValidUntil(),
                        input.availabilityAtp(), input.availabilityObservedAt()))
                .toList();
        QuoteTotals totals = QuoteTotals.of(built);
        Instant validUntil = built.stream().map(QuoteLine::getPriceValidUntil).min(Comparator.naturalOrder())
                .orElseThrow(() -> new DomainException(ErrorCode.VALIDATION_FAILED, "La version no tiene lineas"));
        String hash = QuoteSnapshot.hash(quote.getCurrency(), totals, validUntil, built);
        QuoteVersion version = QuoteVersion.issue(versionId, tenantId, quote.getId(), versionNumber, quote.getCurrency(),
                totals, validUntil, hash, actorId, now);
        versions.save(version);
        lines.saveLines(built);
        return version;
    }

    private List<QuoteLineResponse> views(UUID tenantId, QuoteVersion version) {
        return QuoteSnapshot.canonicalLines(lines.findByTenantIdAndQuoteVersionId(tenantId, version.getId())).stream()
                .map(QuoteLineResponse::from).toList();
    }

    private void publish(UUID tenantId, String eventType, Quote quote, QuoteVersion version, Integer previousVersion) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("quoteId", quote.getId().toString());
        payload.put("quoteNumber", quote.getNumber());
        payload.put("versionId", version.getId().toString());
        payload.put("versionNumber", version.getVersionNumber());
        if (previousVersion != null) {
            payload.put("previousVersionNumber", previousVersion);
        }
        payload.put("partnerId", quote.getPartnerId().toString());
        payload.put("currency", quote.getCurrency());
        payload.put("total", version.getTotal().toPlainString());
        payload.put("snapshotHash", version.getSnapshotHash());
        outboxWriter.append(tenantId, "Quote", quote.getId(), eventType, version.getVersionNumber(), payload);
    }

    /** Listado de cotizaciones del tenant (FE-04): mas recientes primero, filtro opcional por estado. */
    @Transactional(readOnly = true)
    public QuotePageResponse list(String status, Integer page, Integer size) {
        UUID tenantId = TenantContextHolder.require();
        int effectivePage = page == null ? 0 : page;
        int effectiveSize = size == null ? 20 : size;
        if (effectivePage < 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "page debe ser mayor o igual a 0");
        }
        if (effectiveSize < 1 || effectiveSize > 100) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "size debe estar entre 1 y 100");
        }
        String filter = status == null || status.isBlank() ? null : status.trim().toUpperCase(Locale.ROOT);
        if (filter != null) {
            try {
                QuoteStatus.valueOf(filter);
            } catch (IllegalArgumentException error) {
                throw new DomainException(ErrorCode.VALIDATION_FAILED, "status desconocido: " + status);
            }
        }
        List<Quote> all = quotes.findByTenantIdOrderByCreatedAtDesc(tenantId);
        List<Quote> filtered = filter == null ? all
                : all.stream().filter(quote -> quote.getStatus().name().equals(filter)).toList();
        long total = filtered.size();
        int totalPages = total == 0 ? 0 : (int) Math.ceil(total / (double) effectiveSize);
        List<QuoteSummaryResponse> items = filtered.stream().skip((long) effectivePage * effectiveSize)
                .limit(effectiveSize).map(quote -> {
                    QuoteVersion version = versions.findLatest(tenantId, quote.getId()).orElseThrow();
                    return new QuoteSummaryResponse(quote.getId(), quote.getNumber(), quote.getPartnerId(),
                            quote.getCurrency(), quote.getStatus().name(), quote.getCurrentVersion(),
                            version.getTotal().toPlainString(), version.getValidUntil().toString(),
                            quote.getCreatedAt().toString());
                }).toList();
        return new QuotePageResponse(items, effectivePage, effectiveSize, total, totalPages);
    }

    private record LineInput(UUID skuId, int quantity, Integer termMonths, BigDecimal unitPrice, BigDecimal total,
                             UUID priceCalculationId, Instant priceValidUntil, Integer availabilityAtp,
                             Instant availabilityObservedAt) {
    }
}
