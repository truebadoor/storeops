package ru.storeops.core.identity.application;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import ru.storeops.core.flow.application.DomainEventHandler;
import ru.storeops.core.identity.domain.AuditEntry;
import ru.storeops.core.identity.domain.AuditEntryRepository;
import ru.storeops.core.shared.application.port.ClockPort;
import ru.storeops.core.shared.domain.DomainEvent;

/**
 * Пишет журнал аудита.
 *
 * <p>Обработчик доменных событий: {@code supportedEventTypes()} пуст → обрабатывает
 * ВСЕ события из outbox: на каждое событие — строка audit_log
 * (action = event.type, entity = aggregateType/aggregateId, актор — из payload,
 * договорённость: события несут actorUserId/actorUsername/networkId, где применимо).
 *
 * <p>Ручные записи: login_success / login_failure (события без агрегатов) —
 * отдельной транзакцией, чтобы запись пережила откат операции входа.
 *
 * <p>Таблица append-only: UPDATE/DELETE блокируются триггером БД (V1).
 */
@Service
public class AuditWriter implements DomainEventHandler {

    public static final String ACTION_LOGIN_SUCCESS = "login_success";
    public static final String ACTION_LOGIN_FAILURE = "login_failure";
    public static final String ENTITY_AUTH = "auth";

    private final AuditEntryRepository repository;
    private final ClockPort clock;

    public AuditWriter(AuditEntryRepository repository, ClockPort clock) {
        this.repository = repository;
        this.clock = clock;
    }

    /** Пустой set — обрабатываются все типы событий. */
    @Override
    public Set<String> supportedEventTypes() {
        return Set.of();
    }

    @Override
    @Transactional
    public void handle(DomainEvent event) {
        repository.save(AuditEntry.ofEvent(event));
    }

    /** Ручная запись произвольного действия (используется тестами и будущими use cases). */
    @Transactional
    public void record(AuditEntry entry) {
        repository.save(entry);
    }

    /**
     * Запись результата входа. Отдельная транзакция (REQUIRES_NEW): вызывается до
     * выброса {@link InvalidCredentialsException} и должна пережить откат внешней
     * транзакции, если вход вызван внутри одной.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordLogin(UUID userId, String username, UUID networkId, boolean success) {
        Instant now = clock.now();
        var payload = new java.util.LinkedHashMap<String, Object>();
        payload.put("username", username);
        payload.put("outcome", success ? "success" : "failure");
        repository.save(AuditEntry.manual(
                now,
                success ? ACTION_LOGIN_SUCCESS : ACTION_LOGIN_FAILURE,
                ENTITY_AUTH,
                userId != null ? userId.toString() : username,
                userId,
                username,
                networkId,
                payload));
    }
}
