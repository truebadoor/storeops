package ru.storeops.core.identity.application;

/**
 * Port over password hashing. Production adapter: BCrypt (spring-security-crypto),
 * replacement of the hash algorithm is isolated here.
 */
public interface PasswordHasher {

    /** Hashes a raw password (registration / password change). */
    String encode(String rawPassword);

    /** Verifies a raw password against a stored hash (login). */
    boolean matches(String rawPassword, String passwordHash);

    /**
     * Valid bcrypt hash of a random value: comparing against it on «user not found»
     * equalises the response time and prevents username enumeration via timing.
     */
    String timingDummyHash();
}
