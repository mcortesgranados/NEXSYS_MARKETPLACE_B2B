package com.nexsys.marketplace.identity.domain;

/** Efecto de una politica de acceso (WF-13): {@code DENY} prevalece sobre {@code ALLOW}. */
public enum PolicyEffect {

    ALLOW,
    DENY
}
