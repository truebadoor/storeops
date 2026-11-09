package ru.storeops.core.identity.infrastructure.web.dto;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import ru.storeops.core.identity.domain.User;

/** Ответ users API (openapi UserView); пароль не раскрывается. */
public record UserView(
        UUID id,
        String username,
        String fullName,
        String email,
        String phone,
        Set<String> roles,
        UUID networkId,
        UUID storeId,
        UUID contractorId,
        boolean isActive) {

    public static UserView from(User user) {
        return new UserView(
                user.id(),
                user.username(),
                user.fullName(),
                user.email(),
                user.phone(),
                new LinkedHashSet<>(user.roles().stream().map(Enum::name).sorted().toList()),
                user.networkId(),
                user.storeId(),
                user.contractorId(),
                user.isActive());
    }
}
