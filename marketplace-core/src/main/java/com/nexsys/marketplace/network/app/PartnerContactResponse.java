package com.nexsys.marketplace.network.app;

import com.nexsys.marketplace.network.domain.PartnerContact;

import java.time.Instant;
import java.util.UUID;

/** Vista HTTP de un contacto de partner (WF-07). */
public record PartnerContactResponse(UUID id, UUID partnerId, String name, String email, String phone,
                                     String role, Instant createdAt) {

    public static PartnerContactResponse from(PartnerContact contact) {
        return new PartnerContactResponse(contact.getId(), contact.getPartnerId(), contact.getName(),
                contact.getEmail(), contact.getPhone(), contact.getRole(), contact.getCreatedAt());
    }
}

