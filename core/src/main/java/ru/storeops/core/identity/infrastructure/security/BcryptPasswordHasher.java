package ru.storeops.core.identity.infrastructure.security;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;
import ru.storeops.core.identity.application.PasswordHasher;

/**
 * BCrypt-реализация {@link PasswordHasher} (spring-security-crypto).
 * Расчёт dummy-хеша один раз на старте: сравнение с ним на «пользователь не найден»
 * выравнивает время ответа login и не раскрывает существование логина.
 */
@Component
public class BcryptPasswordHasher implements PasswordHasher {

    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    private final String timingDummyHash = encoder.encode("timing-equalizer-" + java.util.UUID.randomUUID());

    @Override
    public String encode(String rawPassword) {
        return encoder.encode(rawPassword);
    }

    @Override
    public boolean matches(String rawPassword, String passwordHash) {
        return encoder.matches(rawPassword, passwordHash);
    }

    @Override
    public String timingDummyHash() {
        return timingDummyHash;
    }
}
