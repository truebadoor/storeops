package ru.storeops.core.identity.domain;

import java.util.UUID;
import ru.storeops.core.shared.domain.Role;

/** Фильтры списка пользователей GET /api/users; null = фильтр не применяется. */
public record UserSearchCriteria(Role role, UUID networkId, UUID contractorId, Boolean isActive) {

    public static UserSearchCriteria empty() {
        return new UserSearchCriteria(null, null, null, null);
    }
}
