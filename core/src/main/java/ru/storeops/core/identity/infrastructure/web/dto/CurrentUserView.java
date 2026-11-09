package ru.storeops.core.identity.infrastructure.web.dto;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import ru.storeops.core.shared.application.port.CurrentUser;

/** Профиль пользователя для /auth/login и /api/me (openapi CurrentUserView). */
public record CurrentUserView(
        UUID id,
        String username,
        String fullName,
        Set<String> roles,
        UUID networkId,
        UUID storeId,
        UUID contractorId) {

    public static CurrentUserView from(CurrentUser user) {
        return new CurrentUserView(
                user.userId(),
                user.username(),
                user.fullName(),
                new LinkedHashSet<>(user.roleNames()),
                user.networkId(),
                user.storeId(),
                user.contractorId());
    }
}
