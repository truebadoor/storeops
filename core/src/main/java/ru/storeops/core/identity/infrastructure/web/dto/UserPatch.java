package ru.storeops.core.identity.infrastructure.web.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;
import java.util.Set;
import java.util.UUID;
import ru.storeops.core.shared.domain.Role;

/**
 * Тело PATCH /api/users/{id} (openapi UserPatch): все поля опциональны,
 * null = не менять. Пароль опционален, если задан — минимум 8 символов.
 */
public record UserPatch(
        @Size(max = 255, message = "ФИО не длиннее 255 символов")
        String fullName,

        @Email(message = "Некорректный email")
        @Size(max = 255, message = "Email не длиннее 255 символов")
        String email,

        @Size(max = 32, message = "Телефон не длиннее 32 символов")
        String phone,

        @Size(min = 8, max = 72, message = "Пароль должен быть от 8 до 72 символов")
        String password,

        Set<Role> roles,

        UUID networkId,
        UUID storeId,
        UUID contractorId,

        Boolean isActive) {
}
