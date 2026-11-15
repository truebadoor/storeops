package ru.storeops.core.ops.application.dto;

import java.time.Instant;
import java.util.UUID;

/** Решение приёмки для API (OpenAPI AcceptanceView; агрегат fulfillment-контекста). */
public record AcceptanceSnapshot(
        UUID id,
        UUID workOrderId,
        String decision,
        String comment,
        UUID decidedBy,
        Instant decidedAt,
        String decidedByName) {

    /** Без обогащения именем — адаптер агрегата читает SQL вне справочника пользователей (#79). */
    public AcceptanceSnapshot(UUID id, UUID workOrderId, String decision, String comment,
                              UUID decidedBy, Instant decidedAt) {
        this(id, workOrderId, decision, comment, decidedBy, decidedAt, null);
    }
}
