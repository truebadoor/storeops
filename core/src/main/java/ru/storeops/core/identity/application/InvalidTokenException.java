package ru.storeops.core.identity.application;

import org.springframework.security.core.AuthenticationException;

/**
 * Токен отклонён при валидации (истёк, подделан, повреждён, неверный издатель).
 * Наследует AuthenticationException, чтобы отклонение на уровне security-цепочки
 * (JwtToCurrentUserConverter) завершилось 401 problem+json, а не 500.
 */
public class InvalidTokenException extends AuthenticationException {

    public InvalidTokenException(String message) {
        super(message);
    }
}
