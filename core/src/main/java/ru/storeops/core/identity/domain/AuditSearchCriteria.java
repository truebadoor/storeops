package ru.storeops.core.identity.domain;

import java.time.Instant;
import java.util.UUID;

/** Фильтры журнала аудита GET /api/audit; null = фильтр не применяется. */
public record AuditSearchCriteria(
        String entityType,
        String entityId,
        String action,
        UUID networkId,
        Instant from,
        Instant to) {
}
