package ru.storeops.core.identity.infrastructure.web.dto;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import ru.storeops.core.identity.domain.AuditEntry;

/** Строка журнала аудита (openapi AuditEntryView). */
public record AuditEntryView(
        Long id,
        Instant occurredAt,
        UUID actorUserId,
        String actorUsername,
        String action,
        String entityType,
        String entityId,
        UUID networkId,
        Map<String, Object> payload) {

    public static AuditEntryView from(AuditEntry entry) {
        return new AuditEntryView(
                entry.id(),
                entry.occurredAt(),
                entry.actorUserId(),
                entry.actorUsername(),
                entry.action(),
                entry.entityType(),
                entry.entityId(),
                entry.networkId(),
                entry.payload());
    }
}
