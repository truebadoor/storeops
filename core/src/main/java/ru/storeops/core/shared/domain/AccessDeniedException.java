package ru.storeops.core.shared.domain;

/** Caller is authenticated but lacks the role/scope for the operation; maps to HTTP 403. */
public class AccessDeniedException extends RuntimeException {

    public AccessDeniedException(String message) {
        super(message);
    }
}
