package ru.storeops.core.shared.domain;

/** Requested aggregate or resource does not exist (or is out of the caller's scope); maps to HTTP 404. */
public class NotFoundException extends RuntimeException {

    public NotFoundException(String message) {
        super(message);
    }

    public static NotFoundException of(String entityType, Object id) {
        return new NotFoundException("%s %s не найден".formatted(entityType, id));
    }
}
