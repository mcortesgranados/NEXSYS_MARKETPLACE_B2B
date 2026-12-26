package com.nexsys.marketplace.catalog.domain;

/**
 * Tipo de licencia de un SKU (WF-10). Un SKU {@code SUBSCRIPTION} o {@code TRIAL} exige {@code termMonths};
 * el hardware suele ir sin licencia (null) y el software perpetuo con {@code PERPETUAL}.
 */
public enum LicenseType {
    PERPETUAL,
    SUBSCRIPTION,
    TRIAL
}
