package com.nexsys.marketplace.ordering.app;

import com.nexsys.marketplace.ordering.domain.Cart;

import java.util.List;
import java.util.UUID;

public record CartResponse(UUID id, UUID partnerId, UUID endCustomerId, String currency, String status,
                           String expiresAt, List<CartLineResponse> lines) {

    public static CartResponse from(Cart cart, List<CartLineResponse> lines) {
        return new CartResponse(cart.getId(), cart.getPartnerId(), cart.getEndCustomerId(), cart.getCurrency(),
                cart.getStatus().name(), cart.getExpiresAt().toString(), lines);
    }
}
