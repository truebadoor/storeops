package ru.storeops.core.identity.application;

import org.springframework.stereotype.Service;
import ru.storeops.core.identity.domain.UserRepository;

/**
 * Use case «вход по логину и паролю».
 *
 * <p>Метод НЕ оборачивать в транзакцию: записи аудита login_failure должны коммититься
 * отдельно от операции входа и переживать выброс исключения
 * ({@code AuditWriter#recordLogin} открывает собственную транзакцию).
 *
 * <p>Модель безопасности токена — stateless: деактивация пользователя после выпуска
 * токена НЕ отклоняет уже выпущенные токены до конца их TTL (claims проверяются
 * подписью и сроком, без обращений к БД). Ревокация — фаза 2 (deny-list).
 */
@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordHasher passwordHasher;
    private final TokenPort tokenPort;
    private final AuditWriter auditWriter;

    public AuthService(UserRepository userRepository, PasswordHasher passwordHasher,
                       TokenPort tokenPort, AuditWriter auditWriter) {
        this.userRepository = userRepository;
        this.passwordHasher = passwordHasher;
        this.tokenPort = tokenPort;
        this.auditWriter = auditWriter;
    }

    public LoginResult login(LoginCommand command) {
        var user = userRepository.findByUsername(command.username()).orElse(null);

        if (user == null) {
            // Выравнивание времени ответа: не даём отличать «нет пользователя» от «неверный пароль».
            passwordHasher.matches(command.password(), passwordHasher.timingDummyHash());
            auditWriter.recordLogin(null, command.username(), null, false);
            throw new InvalidCredentialsException("Неверное имя пользователя или пароль");
        }
        if (!passwordHasher.matches(command.password(), user.passwordHash())) {
            auditWriter.recordLogin(user.id(), user.username(), user.networkId(), false);
            throw new InvalidCredentialsException("Неверное имя пользователя или пароль");
        }
        if (!user.isActive()) {
            auditWriter.recordLogin(user.id(), user.username(), user.networkId(), false);
            throw new InvalidCredentialsException("Учётная запись отключена");
        }

        auditWriter.recordLogin(user.id(), user.username(), user.networkId(), true);
        var principal = user.toCurrentUser();
        return new LoginResult(tokenPort.issue(principal), principal);
    }
}
