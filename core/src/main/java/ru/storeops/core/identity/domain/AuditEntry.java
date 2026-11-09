package ru.storeops.core.identity.domain;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import ru.storeops.core.shared.domain.DomainEvent;

/**
 * Строка append-only журнала аудита (audit_log). Пишется:
 * <ul>
 *   <li>автоматически — обработчиком доменных событий ({@code AuditWriter});</li>
 *   <li>вручную — для событий без агрегатов (login_success / login_failure).</li>
 * </ul>
 * Договорённость: события несут {@code actorUserId}/{@code actorUsername}/{@code networkId}
 * в payload, где это применимо.
 *
 * @param id            bigserial из БД (null до сохранения)
 * @param occurredAt    момент события
 * @param actorUserId   кто совершил действие (если известен)
 * @param actorUsername логин актора
 * @param action        тип действия (для событий — event.type)
 * @param entityType    тип сущности (aggregateType или "auth")
 * @param entityId      идентификатор сущности
 * @param networkId     скоуп сети (если применимо)
 * @param payload       дополнительные данные (jsonb)
 */
public record AuditEntry(
        Long id,
        Instant occurredAt,
        UUID actorUserId,
        String actorUsername,
        String action,
        String entityType,
        String entityId,
        UUID networkId,
        Map<String, Object> payload) {

    /** Запись аудита из доменного события (outbox → AuditWriter). */
    public static AuditEntry ofEvent(DomainEvent event) {
        var payload = event.payload() == null ? Map.<String, Object>of() : event.payload();
        return new AuditEntry(
                null,
                event.occurredAt(),
                parseUuid(payload.get("actorUserId")),
                asString(payload.get("actorUsername")),
                event.type(),
                event.aggregateType(),
                event.aggregateId() == null ? null : event.aggregateId().toString(),
                parseUuid(payload.get("networkId")),
                payload);
    }

    /** Ручная запись (login-события и точечные действия без доменного события). */
    public static AuditEntry manual(Instant occurredAt, String action, String entityType,
                                    String entityId, UUID actorUserId, String actorUsername,
                                    UUID networkId, Map<String, Object> payload) {
        return new AuditEntry(null, occurredAt, actorUserId, actorUsername, action, entityType,
                entityId, networkId, payload == null ? Map.of() : payload);
    }

    private static UUID parseUuid(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return UUID.fromString(value.toString());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static String asString(Object value) {
        return value == null ? null : value.toString();
    }
}
