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
        Instant decidedAt) {
}
