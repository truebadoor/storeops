package ru.storeops.core.shared.domain;

/** Business invariant violation inside the domain model; maps to HTTP 409. */
public class DomainRuleViolationException extends RuntimeException {

    public DomainRuleViolationException(String message) {
        super(message);
    }
}
