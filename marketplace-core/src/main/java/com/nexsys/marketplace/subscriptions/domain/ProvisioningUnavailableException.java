package com.nexsys.marketplace.subscriptions.domain;

/** El fabricante no respondio o rechazo el aprovisionamiento; el saga de WF-37 reintenta con backoff. */
public class ProvisioningUnavailableException extends RuntimeException {

    public ProvisioningUnavailableException(String message) {
        super(message);
    }

    public ProvisioningUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
