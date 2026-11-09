package ru.storeops.core.identity.application;

import ru.storeops.core.shared.application.port.CurrentUser;

/** Результат входа: access-токен + principal, из которого он выпущен. */
public record LoginResult(String token, CurrentUser user) {
}
