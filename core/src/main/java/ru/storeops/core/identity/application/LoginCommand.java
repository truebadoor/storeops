package ru.storeops.core.identity.application;

/** Команда входа: POST /auth/login. */
public record LoginCommand(String username, String password) {
}
