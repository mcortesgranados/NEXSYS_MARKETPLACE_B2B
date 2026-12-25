package com.nexsys.marketplace.identity.app;

/** Token de demo emitido por el emisor local (WF-12). */
public record LocalTokenResponse(String tokenType, String accessToken, long expiresInSeconds) {
}
