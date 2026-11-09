package ru.storeops.core.identity.application;

import java.util.Set;
import java.util.UUID;
import ru.storeops.core.shared.domain.Role;

/** Команда создания пользователя (POST /api/users); password — в открытом виде. */
public record RegisterUserCommand(
        String username,
        String password,
        String fullName,
        String email,
        String phone,
        Set<Role> roles,
        UUID networkId,
        UUID storeId,
        UUID contractorId) {
}
