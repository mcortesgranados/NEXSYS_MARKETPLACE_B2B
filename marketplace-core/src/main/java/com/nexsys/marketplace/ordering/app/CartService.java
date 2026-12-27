package com.nexsys.marketplace.ordering.app;

import com.nexsys.marketplace.ordering.domain.Cart;
import com.nexsys.marketplace.ordering.domain.CartAvailabilityPort;
import com.nexsys.marketplace.ordering.domain.CartLine;
import com.nexsys.marketplace.ordering.domain.CartLineRepository;
import com.nexsys.marketplace.ordering.domain.CartPrice;
import com.nexsys.marketplace.ordering.domain.CartPricingPort;
import com.nexsys.marketplace.ordering.domain.CartRepository;
import com.nexsys.marketplace.ordering.domain.CartStatus;
import com.nexsys.marketplace.shared.audit.Audited;
import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.shared.outbox.app.OutboxWriter;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Carrito (WF-22): cada linea guarda el {@code PriceCalculation} que la respalda (via
 * {@link CartPricingPort}) y la disponibilidad observada (via {@link CartAvailabilityPort}, si existe).
 * {@code addLine} pide siempre un calculo nuevo; {@code recalculate} refresca solo las lineas cuyo precio
 * vencio, con un calculo nuevo (los PriceCalculation previos nunca se modifican) y las marca
 * {@code repriced}. Un carrito {@code EXPIRED} rechaza lineas con {@code 409 CART_EXPIRED}; el job
 * {@code expire-carts} vence los carritos cada 15 min y emite {@code CartExpired}.
 */
@Service
public class CartService {

    private final CartRepository carts;
    private final CartLineRepository lines;
    private final CartPricingPort pricing;
    private final CartAvailabilityPort availability;
    private final OutboxWriter outboxWriter;
    private final Clock clock;
    private final Duration ttl;

    public CartService(CartRepository carts, CartLineRepository lines, CartPricingPort pricing,
                       CartAvailabilityPort availability, OutboxWriter outboxWriter, Clock clock,
                       @Value("${nexsys.cart.ttl-hours:72}") long ttlHours) {
        this.carts = carts;
        this.lines = lines;
        this.pricing = pricing;
        this.availability = availability;
        this.outboxWriter = outboxWriter;
        this.clock = clock;
        this.ttl = Duration.ofHours(ttlHours);
    }

    @Transactional
    @Audited(action = "CartCreated", resourceType = "Cart")
    public CartResponse create(CreateCartRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        String currency = request.currency() == null || request.currency().isBlank() ? "COP" : request.currency();
        Cart cart = carts.save(Cart.create(tenantId, request.partnerId(), request.endCustomerId(), currency,
                clock.instant(), ttl));
        return CartResponse.from(cart, List.of());
    }

    @Transactional
    @Audited(action = "CartLineAdded", resourceType = "Cart")
    public CartResponse addLine(UUID cartId, AddCartLineRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        Instant now = clock.instant();
        Cart cart = load(tenantId, cartId);
        cart.requireActive(now);
        CartPrice price = pricing.quote(cart.getPartnerId(), request.skuId(), request.quantity(), request.termMonths());
        Optional<CartLine> existing = lines.findByTenantIdAndCartIdAndSkuIdAndTermMonths(tenantId, cartId,
                request.skuId(), request.termMonths());
        CartLine line;
        if (existing.isPresent()) {
            line = existing.get();
            line.applyPrice(request.quantity(), request.termMonths(), price.priceCalculationId(), price.unitPrice(),
                    price.finalPrice(), price.validUntil());
        } else {
            line = CartLine.create(tenantId, cartId, request.skuId(), request.quantity(), request.termMonths(),
                    price.priceCalculationId(), price.unitPrice(), price.finalPrice(), price.validUntil(), now);
        }
        availability.availability(request.skuId()).ifPresent(snapshot -> line.recordAvailability(snapshot.atp(),
                snapshot.observedAt()));
        lines.save(line);
        carts.save(cart);
        return CartResponse.from(cart, lineViews(tenantId, cartId));
    }

    @Transactional
    @Audited(action = "CartLineRemoved", resourceType = "Cart")
    public CartResponse removeLine(UUID cartId, UUID lineId, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        Cart cart = load(tenantId, cartId);
        CartLine line = lines.findById(lineId)
                .filter(found -> found.getCartId().equals(cartId))
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Linea no encontrada en el carrito"));
        lines.delete(line);
        return CartResponse.from(cart, lineViews(tenantId, cartId));
    }

    /**
     * Recalculo: solo las lineas con precio vencido piden un PriceCalculation nuevo y quedan
     * {@code repriced}; las demas no cambian. Los calculos anteriores siguen intactos (inmutables).
     */
    @Transactional
    @Audited(action = "CartRecalculated", resourceType = "Cart")
    public CartResponse recalculate(UUID cartId, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        Instant now = clock.instant();
        Cart cart = load(tenantId, cartId);
        cart.requireActive(now);
        for (CartLine line : listLines(tenantId, cartId)) {
            if (line.isPriceValidAt(now)) {
                continue;
            }
            line.markPriceExpired();
            CartPrice price = pricing.quote(cart.getPartnerId(), line.getSkuId(), line.getQuantity(),
                    line.getTermMonths());
            line.reprice(price.priceCalculationId(), price.unitPrice(), price.finalPrice(), price.validUntil());
            availability.availability(line.getSkuId()).ifPresent(snapshot ->
                    line.recordAvailability(snapshot.atp(), snapshot.observedAt()));
            lines.save(line);
        }
        return CartResponse.from(carts.save(cart), lineViews(tenantId, cartId));
    }

    @Transactional(readOnly = true)
    public CartResponse get(UUID cartId) {
        UUID tenantId = TenantContextHolder.require();
        Cart cart = load(tenantId, cartId);
        return CartResponse.from(cart, lineViews(tenantId, cartId));
    }

    /** Job {@code expire-carts}: vence los ACTIVE con {@code expires_at < now} y emite {@code CartExpired}. */
    @Transactional
    public int expireDue(int limit) {
        UUID tenantId = TenantContextHolder.require();
        Instant now = clock.instant();
        int expired = 0;
        for (Cart cart : carts.findByTenantIdAndStatusAndExpiresAtBefore(tenantId, CartStatus.ACTIVE, now)
                .stream().limit(limit).toList()) {
            if (!cart.expireIfDue(now)) {
                continue;
            }
            carts.save(cart);
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("cartId", cart.getId().toString());
            payload.put("partnerId", cart.getPartnerId().toString());
            payload.put("expiresAt", cart.getExpiresAt().toString());
            outboxWriter.append(tenantId, "Cart", cart.getId(), "CartExpired", 1, payload);
            expired++;
        }
        return expired;
    }

    private Cart load(UUID tenantId, UUID cartId) {
        return carts.findByTenantIdAndId(tenantId, cartId)
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Carrito no encontrado"));
    }

    private List<CartLine> listLines(UUID tenantId, UUID cartId) {
        return new ArrayList<>(lines.findByTenantIdAndCartIdOrderByCreatedAtAsc(tenantId, cartId));
    }

    private List<CartLineResponse> lineViews(UUID tenantId, UUID cartId) {
        return listLines(tenantId, cartId).stream().map(CartLineResponse::from).toList();
    }
}
