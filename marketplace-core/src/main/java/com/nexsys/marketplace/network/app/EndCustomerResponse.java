package com.nexsys.marketplace.network.app;

import com.nexsys.marketplace.network.domain.EndCustomer;

import java.time.Instant;
import java.util.UUID;

/** Vista HTTP de un cliente final (WF-07). */
public record EndCustomerResponse(UUID id, UUID resellerId, String legalName, String taxId, String segment,
                                  String country, String status, Instant createdAt) {

    public static EndCustomerResponse from(EndCustomer endCustomer) {
        return new EndCustomerResponse(endCustomer.getId(), endCustomer.getResellerId(), endCustomer.getLegalName(),
                endCustomer.getTaxId(), endCustomer.getSegment(), endCustomer.getCountry(),
                endCustomer.getStatus().name(), endCustomer.getCreatedAt());
    }
}

