package ru.storeops.core.identity.application;

import ru.storeops.core.shared.application.port.CurrentUser;

/**
 * Port over access-token machinery. Production adapter: self-issued HS256 JWT
 * (replacement with Keycloak/OIDC is isolated here).
 */
public interface TokenPort {

    /** Issues an access token embedding the user's identity and ABAC scope. */
    String issue(CurrentUser user);

    /**
     * Decodes and validates a token, restoring {@link CurrentUser}.
     *
     * @throws InvalidTokenException if the token is expired, tampered or malformed
     */
    CurrentUser decode(String token);
}
