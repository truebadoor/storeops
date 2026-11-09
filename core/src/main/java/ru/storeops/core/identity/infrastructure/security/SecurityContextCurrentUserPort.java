package ru.storeops.core.identity.infrastructure.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import ru.storeops.core.shared.application.port.CurrentUser;
import ru.storeops.core.shared.application.port.CurrentUserPort;
import ru.storeops.core.shared.domain.AccessDeniedException;

/** Resolves {@link CurrentUser} from the security context installed by the JWT filter chain. */
@Component
public class SecurityContextCurrentUserPort implements CurrentUserPort {

    @Override
    public CurrentUser require() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof CurrentUser user) {
            return user;
        }
        throw new AccessDeniedException("Аутентификация не выполнена");
    }
}
