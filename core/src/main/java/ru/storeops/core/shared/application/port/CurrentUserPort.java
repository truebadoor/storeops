package ru.storeops.core.shared.application.port;

import java.util.Arrays;
import ru.storeops.core.shared.domain.AccessDeniedException;
import ru.storeops.core.shared.domain.Role;

/** Driven port: resolves the authenticated user of the current request. */
public interface CurrentUserPort {

    /** @return the authenticated user; guaranteed non-null inside an authenticated request. */
    CurrentUser require();

    default CurrentUser requireRole(Role... roles) {
        var user = require();
        if (!user.hasAnyRole(roles)) {
            throw new AccessDeniedException(
                    "Требуется одна из ролей: " + Arrays.stream(roles).map(Enum::name).reduce((a, b) -> a + ", " + b).orElse(""));
        }
        return user;
    }
}
