package ru.storeops.core.identity.infrastructure.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * JWT configuration. {@code secret} is Base64-encoded, at least 32 bytes decoded (HS256).
 * Replacement with Keycloak/OIDC later: only this adapter and {@link JwtTokenAdapter} change.
 */
@ConfigurationProperties(prefix = "storeops.jwt")
public record JwtProperties(String secret, String issuer, long accessTokenTtlMinutes) {

    public JwtProperties {
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("storeops.jwt.secret обязателен (Base64, >= 32 байт)");
        }
    }
}
