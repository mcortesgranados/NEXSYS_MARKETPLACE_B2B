package com.nexsys.marketplace.identity.domain;

/** Estado de una cuenta de usuario (WF-12). Solo un usuario {@code ACTIVE} puede autenticarse. */
public enum UserStatus {
    INVITED,
    ACTIVE,
    SUSPENDED
}
