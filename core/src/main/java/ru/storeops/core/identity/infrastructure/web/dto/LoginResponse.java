package ru.storeops.core.identity.infrastructure.web.dto;

/** Ответ POST /auth/login: access-токен + профиль. */
public record LoginResponse(String token, CurrentUserView user) {
}
