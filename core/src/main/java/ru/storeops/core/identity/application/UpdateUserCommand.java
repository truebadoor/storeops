package ru.storeops.core.identity.application;

import java.util.Set;
import java.util.UUID;
import ru.storeops.core.shared.domain.Role;

/**
 * Команда изменения пользователя (PATCH /api/users/{id}); null = поле не меняется.
 * password — в открытом виде, опционален.
 */
public record UpdateUserCommand(
        String fullName,
        String email,
        String phone,
        String password,
        Set<Role> roles,
        UUID networkId,
        UUID storeId,
        UUID contractorId,
        Boolean isActive) {
}
