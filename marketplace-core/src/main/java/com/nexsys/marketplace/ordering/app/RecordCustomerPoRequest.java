package com.nexsys.marketplace.ordering.app;

import jakarta.validation.constraints.Size;

/** Referencia externa de la orden de compra del cliente que se registra como documento CUSTOMER (WF-28). */
public record RecordCustomerPoRequest(
        @Size(max = 64, message = "externalRef admite hasta 64 caracteres")
        String externalRef
) {
}
