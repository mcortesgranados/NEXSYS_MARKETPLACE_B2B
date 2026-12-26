package com.nexsys.marketplace.network.app;

import com.nexsys.marketplace.network.domain.PartnerAddress;

import java.time.Instant;
import java.util.UUID;

/** Vista HTTP de una direccion de partner (WF-07). */
public record PartnerAddressResponse(UUID id, UUID partnerId, String type, String line1, String city, String region,
                                     String country, String postalCode, Instant createdAt) {

    public static PartnerAddressResponse from(PartnerAddress address) {
        return new PartnerAddressResponse(address.getId(), address.getPartnerId(), address.getType().name(),
                address.getLine1(), address.getCity(), address.getRegion(), address.getCountry(),
                address.getPostalCode(), address.getCreatedAt());
    }
}

