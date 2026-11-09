package ru.storeops.core.identity.infrastructure.web.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.Set;
import java.util.UUID;
import ru.storeops.core.shared.domain.Role;

/** Тело POST /api/users (openapi UserUpsert); пароль обязателен, минимум 8 символов. */
public record UserUpsert(
        @NotBlank(message = "Логин обязателен")
        @Size(max = 64, message = "Логин не длиннее 64 символов")
        String username,

        @NotBlank(message = "Пароль обязателен")
        @Size(min = 8, max = 72, message = "Пароль должен быть от 8 до 72 символов")
        String password,

        @NotBlank(message = "ФИО обязательно")
        @Size(max = 255, message = "ФИО не длиннее 255 символов")
        String fullName,

        @Email(message = "Некорректный email")
        @Size(max = 255, message = "Email не длиннее 255 символов")
        String email,

        @Size(max = 32, message = "Телефон не длиннее 32 символов")
        String phone,

        @NotEmpty(message = "Нужна минимум одна роль")
        Set<Role> roles,

        UUID networkId,
        UUID storeId,
        UUID contractorId) {
}
