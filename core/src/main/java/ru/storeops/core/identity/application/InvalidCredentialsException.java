package ru.storeops.core.identity.application;

/**
 * Неверные учётные данные или отключённая учётная запись при входе; отображается
 * в HTTP 401 (проблема+json обрабатывается локально в AuthController).
 */
public class InvalidCredentialsException extends RuntimeException {

    public InvalidCredentialsException(String message) {
        super(message);
    }
}
