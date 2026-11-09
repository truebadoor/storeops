package ru.storeops.core.identity.infrastructure.web.dto;

import jakarta.validation.constraints.NotBlank;

/** Тело POST /auth/login. */
public record LoginRequest(
        @NotBlank(message = "Логин обязателен") String username,
        @NotBlank(message = "Пароль обязателен") String password) {
}
